package se.skltpnext.experiment001.evidence;

import com.fasterxml.jackson.databind.JsonNode;
import se.skltpnext.experiment001.release.ExperimentRelease;
import se.skltpnext.experiment001.contract.ContractValidators;

import java.nio.file.Path;
import java.util.List;

import static se.skltpnext.experiment001.evidence.ExtendedReadChecks.receiver;
import static se.skltpnext.experiment001.evidence.JsonSupport.MAPPER;

/** Reconstruct each outcome from HTTP, contract, decision and receiver observations. */
public final class MediaTypeOracle {
    public static final List<String> VARIANTS = List.of("wrong-content-type", "unacceptable-accept");
    public static final String SCENARIO = "E001-CON-003";
    private final ExtendedReadChecks read;
    private final PhaseFourEvidence runtime;
    private final ContractValidators contracts;
    private final JsonNode responses;

    public MediaTypeOracle(Path root, String run) {
        var release = ExperimentRelease.forRuntime(root);
        contracts = new ContractValidators(release);
        responses = JsonSupport.readResource(release.contract())
                .required("paths").required("/synthetic-records/{recordId}").required("get").required("responses");
        read = new ExtendedReadChecks(new PhaseFourEvidence(root, run, true), SCENARIO, release);
        runtime = new PhaseFourEvidence(root, run, false);
    }

    public record Result(String status, int expectedStatus, int httpStatus, boolean documented,
                         boolean problemMatches, boolean providerPassed, boolean consumerPassed, boolean deniedBeforeRead,
                         boolean recoveryPassed, List<Long> dependencyMillis) implements ExtendedReadEvidence.Outcome {
        public String details() { return "HTTP " + httpStatus + " documented=" + documented + " recovery=" + recoveryPassed; }
    }

    public Result evaluate(String variant) {
        if (!VARIANTS.contains(variant)) throw new IllegalArgumentException("Unknown media variant");
        boolean wrongType = variant.equals("wrong-content-type");
        int expected = wrongType ? 415 : 406;
        String reason = wrongType ? "unsupported-media-type" : "not-acceptable";
        String recovery = variant + "-recovery";
        try {
            var http = exchange(variant, wrongType ? "application/json" : "text/plain",
                    wrongType ? List.of("text/plain") : List.of());
            var positive = exchange(recovery, "application/json", List.of());
            var status = http.required("status").intValue();
            boolean documented = responses.has(Integer.toString(status));
            var checks = read.validations(variant);
            boolean provider = checks.get(2).equals("pass");
            boolean consumer = checks.get(3).equals("pass");
            if (status >= 400) {
                boolean observed = contracts.observeResponse("oracle", status, http.required("responseType").required(0).asText(),
                        http.required("problem").textValue()).passed();
                if (observed != provider || observed != consumer) throw new IllegalStateException("Conflicting validation");
            }
            var decisions = read.rows("telemetry/decisions.jsonl", variant);
            var calls = read.rows("network/payload-call-ledger.jsonl", variant);
            var errors = read.rows("errors/external.jsonl", variant);
            if (decisions.isEmpty() || calls.isEmpty() || (status >= 400 && errors.isEmpty()))
                throw new IllegalStateException("Missing observations");
            boolean problem = status == expected && problemMatches(http, errors, expected, reason);
            boolean rejected = decisions.stream().filter(d -> d.path("component").asText().equals("producer"))
                    .map(ExtendedReadChecks::decision).toList().equals(List.of("producer.media-type/deny/" + reason))
                    && decisions.stream().noneMatch(d -> d.path("checkpoint").asText().equals("producer.business-operation"))
                    && calls.size() == 2 && receiver(calls.getFirst(), "authorization-server", "POST", false)
                    && receiver(calls.getLast(), "producer-b", "GET", false);
            boolean recovered = read.allowed(recovery, false) && positive.required("status").asInt() == 200
                    && positive.required("responseType").equals(MAPPER.valueToTree(List.of("application/json")));
            boolean valid = problem && documented && provider && consumer && rejected && recovered
                    && decisions.stream().noneMatch(d -> d.path("component").asText().equals("consumer"));
            return new Result(valid ? "pass" : "fail", expected, status, documented, problem,
                    provider, consumer, rejected, recovered, read.dependencyMillis(variant, recovery));
        } catch (Exception incomplete) {
            return new Result("inconclusive", expected, 0, false, false, false, false, false, false, List.of());
        }
    }

    private JsonNode exchange(String variant, String accept, List<String> contentType) throws Exception {
        var exchanges = runtime.rows("private/media.jsonl", SCENARIO, variant);
        if (exchanges.size() != 1) throw new IllegalStateException("Missing or repeated exchange");
        var http = exchanges.getFirst();
        if (!http.required("method").asText().equals("GET")
                || !http.required("accept").equals(MAPPER.valueToTree(List.of(accept)))
                || !http.required("contentType").equals(MAPPER.valueToTree(contentType))
                || !http.required("status").isInt()) throw new IllegalStateException("Invalid media stimulus");
        return http;
    }

    private boolean problemMatches(JsonNode http, List<JsonNode> errors, int status, String reason) throws Exception {
        String body = http.required("problem").textValue();
        String type = "urn:skltp-next:experiment-001:error:" + reason;
        var problem = MAPPER.readTree(body);
        return errors.size() == 1 && errors.getFirst().required("status").asInt() == status
                && errors.getFirst().required("problemType").asText().equals(type)
                && errors.getFirst().required("component").asText().equals("producer")
                && http.required("responseType").equals(MAPPER.valueToTree(List.of("application/problem+json")))
                && problem.required("status").asInt() == status && problem.required("type").asText().equals(type)
                && !problem.has("detail") && problem.size() == 3 && problem.required("title").isTextual();
    }

}
