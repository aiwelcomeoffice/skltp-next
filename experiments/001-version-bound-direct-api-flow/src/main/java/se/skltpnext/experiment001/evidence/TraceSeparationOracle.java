package se.skltpnext.experiment001.evidence;

import com.fasterxml.jackson.databind.JsonNode;
import io.opentelemetry.api.trace.SpanId;
import io.opentelemetry.api.trace.TraceId;
import se.skltpnext.experiment001.ExperimentConfig;
import se.skltpnext.experiment001.release.ExperimentRelease;

import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static se.skltpnext.experiment001.evidence.ExtendedReadChecks.receiver;

/** Reconstruct the client input, parentage, independent policy checks and separate audit writes. */
public final class TraceSeparationOracle {
    public static final String SCENARIO = "E001-OBS-004";
    public static final List<String> VARIANTS = List.of("reused-known-trace-id", "forged-valid-trace-id");
    private static final String UUID_PATTERN = "[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}";
    private final Path root;
    private final String run;
    private final String source;
    private final PhaseFourEvidence runtime;
    private final ExtendedReadChecks read;

    public TraceSeparationOracle(Path root, String run, String source) {
        this.root = root;
        this.run = run;
        this.source = source;
        runtime = new PhaseFourEvidence(root, run);
        read = new ExtendedReadChecks(new PhaseFourEvidence(root, run, true), SCENARIO, ExperimentRelease.CORE);
    }

    public record Call(String auditRef, String decisionRef, int expectedHttpStatus, int httpStatus, String policyResult,
                       boolean traceLinked, boolean resourceMatches, boolean decisionMatchesAudit,
                       boolean contractPassed, boolean operationPassed, boolean passed) { }
    public record Result(String status, String sourceRunId, String sourceReportSha256, String traceRef,
                         boolean distinctReferences, List<Call> calls, List<Long> dependencyMillis)
            implements ExtendedReadEvidence.Outcome {
        public String details() { return "HTTP " + calls.stream().map(Call::httpStatus).toList()
                + " distinct=" + distinctReferences; }
    }

    public Result evaluate(String variant) {
        if (!VARIANTS.contains(variant)) throw new IllegalArgumentException("Unknown separation variant");
        try {
            var prior = CompletedTrace.load(root, run, source);
            String trace = input(variant).required("externalId").asText();
            if (!TraceId.isValid(trace)) throw new IllegalStateException("Missing external id");
            boolean origin = variant.equals("reused-known-trace-id") ? trace.equals(prior.traceId())
                    : !prior.traceIds().contains(trace);
            String repeat = variant + "-repeat";
            String deny = variant + "-deny";
            var spanIds = new HashSet<String>();
            var calls = List.of(check(variant, trace, true, false, spanIds),
                    check(repeat, trace, false, false, spanIds), check(deny, trace, false, true, spanIds));
            boolean distinct = distinctReferences(prior);
            boolean valid = origin && distinct && calls.stream().allMatch(Call::passed);
            return new Result(valid ? "pass" : "fail", source, prior.reportSha256(), trace, distinct,
                    calls, read.dependencyMillis(variant, repeat, deny));
        } catch (Exception incomplete) {
            return new Result("inconclusive", null, null, null, false, List.of(), List.of());
        }
    }

    private Call check(String id, String trace, boolean first, boolean deny, Set<String> spanIds) throws Exception {
        var request = input(id);
        var spans = read.rows("telemetry/spans.jsonl", id);
        var client = only(spans.stream().filter(s -> "consumer".equals(s.required("component").asText())).toList());
        var server = only(spans.stream().filter(s -> "producer".equals(s.required("component").asText())).toList());
        String clientId = client.required("spanId").asText();
        String serverId = server.required("spanId").asText();
        boolean linked = spans.size() == 2 && SpanId.isValid(clientId) && SpanId.isValid(serverId)
                && spanIds.add(clientId) && spanIds.add(serverId)
                && "consumer.direct-read".equals(client.required("name").asText())
                && "producer.synthetic-read".equals(server.required("name").asText())
                && "2222222222222222".equals(client.required("parentSpanId").asText())
                && clientId.equals(server.required("parentSpanId").asText())
                && clientId.equals(request.required("spanId").asText())
                && trace.equals(request.required("externalId").asText())
                && spans.stream().allMatch(s -> trace.equals(s.required("traceId").asText())
                        && (deny ? "error" : "ok").equals(s.required("status").asText()));

        var decisions = read.rows("telemetry/decisions.jsonl", id);
        var policy = only(decisions.stream().filter(d -> "producer.authorization".equals(d.required("checkpoint").asText())).toList());
        var audit = only(read.rows("audit/records.jsonl", id));
        JsonSupport.validateResource("experiment-001/schemas/audit-event-phase-3.schema.json", audit, "Read audit");
        String expectedPolicy = deny ? "phase-2-local-deny-1.0.0" : ExperimentConfig.POLICY_VERSION;
        String result = policy.required("result").asText();
        boolean bound = "producer".equals(policy.required("component").asText())
                && "authorization".equals(policy.required("category").asText())
                && expectedPolicy.equals(policy.required("policyVersion").asText())
                && "producer-b".equals(audit.required("decidingParty").asText())
                && "ORG_A".equals(audit.required("organizationRef").asText())
                && "SYSTEM_A".equals(audit.required("systemRef").asText())
                && "CLIENT_A".equals(audit.required("clientRef").asText())
                && "1.0.0".equals(audit.required("releaseVersion").asText())
                && List.of("checkpoint", "result", "reason", "policyVersion").stream()
                    .allMatch(key -> audit.required(key).equals(policy.required(key)));
        var errors = read.rows("errors/external.jsonl", id);
        boolean operation = deny ? denied(id, decisions, errors) : read.allowed(id, first) && errors.isEmpty();
        int status = request.required("httpStatus").intValue();
        int expected = deny ? 403 : 200;
        boolean resource = request.required("resourceMatches").asBoolean()
                && read.rows("network/payload-call-ledger.jsonl", id).stream()
                    .filter(r -> "producer-b".equals(r.required("receiver").asText()))
                    .allMatch(r -> "/synthetic-records/{recordId}".equals(r.required("pathTemplate").asText()));
        boolean contract = read.validations(id).stream().allMatch("pass"::equals);
        boolean valid = linked && bound && operation && resource && contract
                && status == expected && result.equals(deny ? "deny" : "allow");
        return new Call(safeRef(audit, "auditRecordId", "AUDIT-"), safeRef(policy, "decisionRef", "DECISION-"),
                expected, status, result, linked, resource, bound, contract, operation, valid);
    }

    private boolean denied(String id, List<JsonNode> decisions, List<JsonNode> errors) throws Exception {
        var calls = read.rows("network/payload-call-ledger.jsonl", id);
        return calls.size() == 1 && receiver(calls.getFirst(), "producer-b", "GET", false)
                && errors.size() == 1 && errors.getFirst().required("status").intValue() == 403
                && "urn:skltp-next:experiment-001:error:local-policy-deny".equals(errors.getFirst().required("problemType").asText())
                && decisions.stream().filter(d -> d.required("checkpoint").asText().startsWith("producer."))
                    .map(ExtendedReadChecks::decision).toList().equals(List.of(
                            "producer.token-validation/allow/rfc9068-token-valid",
                            "producer.sender-constraint/allow/dpop-resource-proof-valid",
                            "producer.authorization/deny/local-policy-deny"));
    }

    // Compare the underlying 128 bits, so adding a prefix or UUID separators cannot hide reuse.
    private boolean distinctReferences(CompletedTrace prior) throws Exception {
        var used = new HashSet<>(prior.traceIds());
        for (String audit : prior.auditIds()) used.add(bits(audit));
        if (!used.add(input("forged-valid-trace-id").required("externalId").asText())) return false;
        for (String variant : VARIANTS) {
            for (String id : List.of(variant, variant + "-repeat", variant + "-deny")) {
                var audit = only(read.rows("audit/records.jsonl", id));
                var decision = only(read.rows("telemetry/decisions.jsonl", id).stream()
                        .filter(d -> d.has("decisionRef")).toList());
                String auditRef = safeRef(audit, "auditRecordId", "AUDIT-");
                String decisionRef = safeRef(decision, "decisionRef", "DECISION-");
                if ("invalid".equals(auditRef) || "invalid".equals(decisionRef)
                        || !used.add(bits(auditRef)) || !used.add(bits(decisionRef))) return false;
            }
        }
        return true;
    }

    private static String bits(String ref) { return ref.substring(ref.indexOf('-') + 1).replace("-", ""); }

    private static String safeRef(JsonNode row, String field, String prefix) {
        String ref = row.required(field).asText();
        return ref.matches(prefix + UUID_PATTERN) ? ref : "invalid";
    }

    private JsonNode input(String id) throws Exception {
        return only(runtime.rows("private/separation.jsonl", SCENARIO, id));
    }

    private static JsonNode only(List<JsonNode> rows) {
        if (rows.size() != 1) throw new IllegalStateException("Missing or repeated observation");
        return rows.getFirst();
    }
}
