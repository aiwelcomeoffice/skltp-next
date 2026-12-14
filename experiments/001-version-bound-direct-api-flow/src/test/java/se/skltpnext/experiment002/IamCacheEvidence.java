package se.skltpnext.experiment002;

import com.fasterxml.jackson.databind.JsonNode;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

final class IamCacheEvidence {
    private IamCacheEvidence() {}

    static List<Map<String, JsonNode>> checkAges(Instant issued, List<JsonNode> events) {
        var states = List.of("miss", "hit", "source-unavailable", "source-unavailable");
        var ages = List.of(5000L, 5000L, 30000L, 30001L);
        var observations = new ArrayList<Map<String, JsonNode>>();
        assertEquals(ages.size(), events.size());
        for (int i = 0; i < events.size(); i++) {
            var event = events.get(i);
            long age = ages.get(i);
            assertEquals(1, event.required("revision").asInt());
            assertEquals(15000, event.required("ttlMillis").asLong());
            assertEquals(30000, event.required("maxStalenessMillis").asLong());
            assertEquals(states.get(i), event.required("cacheState").asText());
            assertEquals(issued.plusSeconds(5), Instant.parse(event.required("fetchedAt").asText()));
            assertEquals(issued.plusMillis(age), Instant.parse(event.required("observedAt").asText()));
            assertEquals(age, event.required("ageMillis").asLong());
            assertEquals(age - 5000, event.required("cacheAgeMillis").asLong());
            assertEquals(age > 30000 ? "stale" : "valid", event.required("reason").asText());
            observations.add(Map.of("step", event.required("variantId"), "revision", event.required("revision"),
                    "cacheState", event.required("cacheState"), "ageMillis", event.required("ageMillis"),
                    "cacheAgeMillis", event.required("cacheAgeMillis"), "result", event.required("result"),
                    "reason", event.required("reason")));
        }
        return observations;
    }

    static Map<String, JsonNode> checkDenial(List<JsonNode> decisions, JsonNode audit, JsonNode call) {
        assertEquals(List.of("metadata.iam/deny/stale", "producer.token-validation/deny/invalid-credential-or-contract"),
                decisions.stream().map(d -> d.required("checkpoint").asText() + "/" + d.required("result").asText()
                        + "/" + d.required("reason").asText()).toList());
        var denial = decisions.getFirst();
        assertEquals("metadata_validation", denial.required("category").asText());
        assertEquals("producer-b", audit.required("decidingParty").asText());
        for (String key : List.of("checkpoint", "result", "reason"))
            assertEquals(denial.required(key), audit.required(key));
        OutageEvidence.checkReceiver(call, "producer-b", "GET", false);
        return Map.of("checkpoint", denial.required("checkpoint"), "reason", denial.required("reason"),
                "auditResult", audit.required("result"), "payloadReceived", call.required("apiDataReceived"),
                "additionalReason", decisions.getLast().required("reason"));
    }
}
