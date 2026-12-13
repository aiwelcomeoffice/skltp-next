package se.skltpnext.experiment001.evidence;

import com.fasterxml.jackson.databind.JsonNode;
import io.opentelemetry.api.trace.SpanId;
import io.opentelemetry.api.trace.TraceId;
import se.skltpnext.experiment001.release.ExperimentRelease;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/** Rebuild the synthetic input and the expected outbound parent from independent SDK exports. */
public final class TraceBoundaryOracle {
    public static final String SCENARIO = "E001-OBS-003";
    public static final List<String> VARIANTS = List.of("malformed", "all-zero", "oversized", "disallowed-tracestate");
    private final ExtendedReadChecks read;
    private final PhaseFourEvidence runtime;
    private final Path registry;

    public TraceBoundaryOracle(Path root, String run) {
        read = new ExtendedReadChecks(new PhaseFourEvidence(root, run, true), SCENARIO, ExperimentRelease.CORE);
        runtime = new PhaseFourEvidence(root, run);
        registry = root.resolve("private/canaries.jsonl");
    }

    public record Result(String status, String reason, String action, boolean parentMatches,
                         boolean propagationSafe, String authorizationResult, int httpStatus,
                         boolean recoveryPassed, List<Long> dependencyMillis) implements ExtendedReadEvidence.Outcome {
        public String details() { return action + " policy=" + authorizationResult + " recovery=" + recoveryPassed; }
    }

    private record Check(String reason, String action, boolean parentMatches, boolean safe,
                         String policy, int http, boolean readPassed) {
        boolean passed() { return parentMatches && safe && readPassed && policy.equals("allow") && http == 200; }
    }

    public Result evaluate(String variant) {
        if (!VARIANTS.contains(variant)) throw new IllegalArgumentException("Unknown trace variant");
        String recovery = variant + "-recovery";
        try {
            var check = check(variant, true);
            boolean recovered = check(recovery, false).passed();
            return new Result(check.passed() && recovered ? "pass" : "fail", check.reason(), check.action(),
                    check.parentMatches(), check.safe(), check.policy(), check.http(), recovered,
                    read.dependencyMillis(variant, recovery));
        } catch (Exception incomplete) {
            return new Result("inconclusive", "unknown", "unknown", false, false, "unknown", 0, false, List.of());
        }
    }

    private Check check(String variant, boolean stimulus) throws Exception {
        var observations = runtime.rows("private/trace.jsonl", SCENARIO, variant);
        var spans = read.rows("telemetry/spans.jsonl", variant);
        var server = component(spans, "producer");
        var client = component(spans, "consumer");
        var boundary = component(observations, "producer");
        var response = component(observations, "consumer");
        String clientId = client.required("spanId").asText();
        String serverId = server.required("spanId").asText();
        String trace = server.required("traceId").asText();
        String parent = server.required("parentSpanId").asText();
        if (!clientId.equals(response.required("spanId").asText()) || !SpanId.isValid(clientId)
                || !client.required("traceId").asText().equals("1".repeat(32))
                || !client.required("parentSpanId").asText().equals("2".repeat(16))
                || !client.required("name").asText().equals("consumer.direct-read")
                || !server.required("name").asText().equals("producer.synthetic-read"))
            throw new IllegalStateException("Inconsistent span evidence");

        String expectedReason = verifyInput(variant, boundary, clientId);
        boolean restart = stimulus && !variant.equals("disallowed-tracestate");
        boolean root = parent.equals(SpanId.getInvalid()) && !trace.equals(client.required("traceId").asText());
        boolean child = parent.equals(clientId) && trace.equals(client.required("traceId").asText());
        boolean relation = TraceId.isValid(trace) && SpanId.isValid(serverId) && !serverId.equals(clientId)
                && (restart ? root && freshTrace(variant, trace) : child);
        // A new SDK trace may set the random-id bit. Match the actual exported flags.
        String flags = server.required("traceFlags").asText();
        boolean safe = boundary.required("stateEmpty").asBoolean() && boundary.required("parentOnly").asBoolean()
                && (flags.equals("01") || (root && flags.equals("03")))
                && digest("00-" + trace + "-" + serverId + "-" + flags).equals(boundary.required("outboundDigest").asText());
        String action = root ? "restarted" : !child ? "unrelated"
                : variant.equals("disallowed-tracestate") && safe ? "sanitized" : "continued";
        var decisions = read.rows("telemetry/decisions.jsonl", variant).stream()
                .filter(d -> "producer.authorization".equals(d.required("checkpoint").asText())).toList();
        if (decisions.size() != 1) throw new IllegalStateException("Missing or repeated authorization");
        var decision = decisions.getFirst();
        String reason = boundary.required("reason").asText();
        boolean passed = read.allowed(variant, stimulus) && expectedReason.equals(reason)
                && "producer".equals(decision.required("component").asText())
                && "authorization".equals(decision.required("category").asText())
                && response.required("contractPassed").asBoolean()
                && spans.stream().allMatch(s -> s.required("status").asText().equals("ok"))
                && read.rows("errors/external.jsonl", variant).isEmpty();
        return new Check(reason, action, relation, safe, decision.required("result").asText(),
                response.required("httpStatus").intValue(), passed);
    }

    private boolean freshTrace(String variant, String trace) throws Exception {
        for (String other : VARIANTS) {
            if (variant.equals(other)) continue;
            for (var span : read.rows("telemetry/spans.jsonl", other))
                if (trace.equals(span.required("traceId").asText())) return false;
        }
        return true;
    }

    private String verifyInput(String variant, JsonNode boundary, String id) throws Exception {
        String normal = "00-" + "1".repeat(32) + "-" + id + "-01";
        String expected = switch (variant) {
            case "malformed" -> normal.substring(0, normal.length() - 4) + "z-01";
            case "all-zero" -> "00-" + TraceId.getInvalid() + "-" + id + "-01";
            case "oversized" -> normal + "a".repeat(256 - normal.length());
            default -> normal;
        };
        String state = "";
        if ("disallowed-tracestate".equals(variant)) {
            String first = "E001-TRACE-A-" + id;
            String second = "E001-TRACE-B-" + id;
            var missing = new java.util.HashSet<>(List.of(first, second));
            for (String line : Files.readAllLines(registry)) {
                if (line.isBlank()) continue;
                var entry = JsonSupport.MAPPER.readTree(line);
                if (entry.required("type").asText().equals("sensitive_claim"))
                    missing.remove(entry.required("value").asText());
            }
            if (!missing.isEmpty())
                throw new IllegalStateException("Missing trace canaries");
            state = "first=" + first + ",second=" + second;
        }
        if (!digest(expected).equals(boundary.required("parentDigest").asText())
                || !digest(state).equals(boundary.required("stateDigest").asText()))
            throw new IllegalStateException("Unexpected trace stimulus");
        return switch (variant) {
            case "all-zero" -> "zero-trace-id";
            case "disallowed-tracestate" -> "external-state-disallowed";
            case "malformed", "oversized" -> variant;
            default -> "valid";
        };
    }

    private static String digest(String value) {
        return JsonSupport.sha256(value.getBytes(StandardCharsets.UTF_8));
    }

    private static JsonNode component(List<JsonNode> pair, String name) {
        if (pair.size() != 2) throw new IllegalStateException("Missing or repeated trace evidence");
        return pair.stream().filter(row -> name.equals(row.required("component").asText())).findFirst().orElseThrow();
    }
}
