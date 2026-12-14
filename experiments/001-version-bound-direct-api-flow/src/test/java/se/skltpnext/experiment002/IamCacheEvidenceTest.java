package se.skltpnext.experiment002;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;
import se.skltpnext.experiment001.evidence.JsonSupport;

import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertThrows;

class IamCacheEvidenceTest {
    private static final Instant ISSUED = Instant.EPOCH;
    private final ObjectNode denial = JsonSupport.MAPPER.createObjectNode()
            .put("checkpoint", "metadata.iam").put("category", "metadata_validation")
            .put("result", "deny").put("reason", "stale");
    private final ObjectNode fallback = JsonSupport.MAPPER.createObjectNode()
            .put("checkpoint", "producer.token-validation").put("result", "deny")
            .put("reason", "invalid-credential-or-contract");
    private final ObjectNode audit = denial.deepCopy().put("decidingParty", "producer-b");
    private final ObjectNode call = JsonSupport.MAPPER.createObjectNode()
            .put("receiver", "producer-b").put("method", "GET").put("apiDataReceived", false);
    private final List<JsonNode> decisions = List.of(denial, fallback);

    private static ObjectNode event(String step, String state, long age) {
        return JsonSupport.MAPPER.createObjectNode().put("variantId", step).put("revision", 1)
                .put("ttlMillis", 15000).put("maxStalenessMillis", 30000).put("cacheState", state)
                .put("observedAt", ISSUED.plusMillis(age).toString()).put("ageMillis", age)
                .put("fetchedAt", ISSUED.plusSeconds(5).toString()).put("cacheAgeMillis", age - 5000)
                .put("result", age > 30000 ? "deny" : "allow").put("reason", age > 30000 ? "stale" : "valid");
    }

    @Test
    void requiresOriginalFetchAndSignedAgeOnBothSidesOfTheBoundary() {
        var before = event("before", "miss", 5000);
        var hit = event("offline-read", "hit", 5000);
        var limit = event("iam-limit", "source-unavailable", 30000);
        var stale = event("iam-stale", "source-unavailable", 30001);
        IamCacheEvidence.checkAges(ISSUED, List.of(before, hit, limit, stale));
        for (var wrong : List.of(stale.deepCopy().put("ageMillis", 25001), stale.deepCopy().put("revision", 2),
                stale.deepCopy().put("cacheAgeMillis", 30001), stale.deepCopy().put("cacheState", "revalidated"),
                stale.deepCopy().put("fetchedAt", ISSUED.plusSeconds(30).toString()).put("cacheAgeMillis", 1))) {
            assertThrows(AssertionError.class, () -> IamCacheEvidence.checkAges(ISSUED, List.of(before, hit, limit, wrong)));
        }
        limit.put("reason", "stale");
        assertThrows(AssertionError.class, () -> IamCacheEvidence.checkAges(ISSUED, List.of(before, hit, limit, stale)));
    }

    @Test
    void requiresMatchingAuditAndStalenessAsTheCause() {
        IamCacheEvidence.checkDenial(decisions, audit, call);
        audit.put("reason", "expired");
        assertThrows(AssertionError.class, () -> IamCacheEvidence.checkDenial(decisions, audit, call));
        for (String reason : List.of("expired", "signing-key-revoked", "unavailable")) {
            denial.put("reason", reason);
            audit.put("reason", reason);
            assertThrows(AssertionError.class, () -> IamCacheEvidence.checkDenial(decisions, audit, call));
        }
    }

    @Test
    void rejectsFurtherProcessingOrPayload() {
        var policy = fallback.deepCopy().put("checkpoint", "producer.authorization");
        assertThrows(AssertionError.class, () -> IamCacheEvidence.checkDenial(List.of(denial, fallback, policy), audit, call));
        call.put("apiDataReceived", true);
        assertThrows(AssertionError.class, () -> IamCacheEvidence.checkDenial(decisions, audit, call));
    }
}
