package se.skltpnext.experiment001.evidence;

import com.fasterxml.jackson.databind.JsonNode;
import se.skltpnext.experiment001.ExperimentConfig;
import se.skltpnext.experiment001.release.ExperimentRelease;
import se.skltpnext.experiment001.contract.ContractValidators;

import java.util.List;

/** Shared observations for a DPoP read and its clean control. */
record ExtendedReadChecks(PhaseFourEvidence events, String scenario, ExperimentRelease release) {
    List<Long> dependencyMillis(String variant, String... controls) throws Exception {
        var durations = new java.util.ArrayList<Long>();
        var requests = new java.util.ArrayList<String>();
        requests.add(variant);
        requests.addAll(List.of(controls));
        for (String id : requests) {
            var dependencies = rows("telemetry/dependencies.jsonl", id).stream()
                    .filter(d -> List.of("authorization-server", "producer").contains(d.path("dependency").asText()))
                    .toList();
            var expectedCalls = id.equals(variant) ? List.of("authorization-server", "producer") : List.of("producer");
            if (!dependencies.stream().map(d -> d.required("dependency").asText()).toList().equals(expectedCalls))
                throw new IllegalStateException("Missing or repeated dependency");
            for (var dependency : dependencies) {
                if (dependency.required("attempts").asInt() != 1 || dependency.required("timeoutMillis").asInt() != 300)
                    throw new IllegalStateException("Unexpected attempt or timeout");
                durations.add(dependency.required("durationMillis").longValue());
            }
        }
        return List.copyOf(durations);
    }

    boolean allowed(String variant, boolean withTokenRequest) throws Exception {
        var calls = rows("network/payload-call-ledger.jsonl", variant);
        var decisions = rows("telemetry/decisions.jsonl", variant);
        var checks = validations(variant);
        var audits = rows("audit/records.jsonl", variant);
        if (audits.size() != 1 || !release.version().equals(audits.getFirst().required("releaseVersion").asText()))
            throw new IllegalStateException("Inconsistent read audit");
        if (decisions.isEmpty() || calls.isEmpty()) throw new IllegalStateException("Missing read evidence");
        return checks.stream().allMatch("pass"::equals)
                && "producer.authorization".equals(audits.getFirst().required("checkpoint").asText())
                && "allow".equals(audits.getFirst().required("result").asText())
                && "local-policy-allow".equals(audits.getFirst().required("reason").asText())
                && calls.size() == (withTokenRequest ? 2 : 1)
                && (!withTokenRequest || receiver(calls.getFirst(), "authorization-server", "POST", false))
                && receiver(calls.getLast(), "producer-b", "GET", true)
                && decisions.stream().noneMatch(d -> d.path("result").asText().equals("deny"))
                && decisions.stream().filter(d -> d.path("checkpoint").asText().startsWith("producer."))
                    .map(ExtendedReadChecks::decision).toList().equals(List.of(
                            "producer.token-validation/allow/rfc9068-token-valid",
                            "producer.sender-constraint/allow/dpop-resource-proof-valid",
                            "producer.authorization/allow/local-policy-allow",
                            "producer.business-operation/allow/synthetic-read-executed"));
    }

    List<String> validations(String variant) throws Exception {
        var checks = rows("contract/validations.jsonl", variant);
        String validator = ContractValidators.kappaId();
        if (!checks.stream().map(c -> c.required("role").asText() + "/" + c.required("phase").asText())
                .toList().equals(List.of("consumer/request", "provider/request", "provider/response", "consumer/response"))
                || checks.stream().anyMatch(c -> !ExperimentConfig.CONTRACT_ID.equals(c.path("contractId").asText())
                        || !release.version().equals(c.path("contractVersion").asText())
                        || !validator.equals(c.path("validator").asText())
                        || !List.of("pass", "denied").contains(c.path("result").asText())))
            throw new IllegalStateException("Incomplete contract observations");
        return checks.stream().map(c -> c.required("result").asText()).toList();
    }

    static String decision(JsonNode d) {
        return d.required("checkpoint").asText() + "/" + d.required("result").asText() + "/" + d.required("reason").asText();
    }

    static boolean receiver(JsonNode call, String target, String method, boolean payload) {
        return call.required("receiver").asText().equals(target) && call.required("method").asText().equals(method)
                && call.required("sender").asText().equals("consumer-a")
                && call.required("apiDataReceived").isBoolean() && call.required("apiDataReceived").asBoolean() == payload;
    }

    List<JsonNode> rows(String channel, String variant) throws Exception {
        return events.rows(channel, scenario, variant);
    }
}
