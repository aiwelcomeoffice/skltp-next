package se.skltpnext.experiment002;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;
import se.skltpnext.experiment001.evidence.JsonSupport;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertThrows;

class RevocationEvidenceTest {
    private final ObjectNode iam = JsonSupport.MAPPER.createObjectNode()
            .put("family", "iam").put("revision", 2).put("cacheState", "invalidated").put("result", "allow")
            .put("propagationMillis", 1000).put("ageMillis", 1000).put("maxStalenessMillis", 30000);
    private final ObjectNode accepted = JsonSupport.MAPPER.createObjectNode()
            .put("checkpoint", "metadata.iam").put("result", "allow").put("reason", "valid");
    private final ObjectNode denial = JsonSupport.MAPPER.createObjectNode()
            .put("checkpoint", "producer.token-validation").put("category", "token_validation")
            .put("result", "deny").put("reason", "signing-key-revoked");
    private final ObjectNode audit = denial.deepCopy().put("decidingParty", "producer-b");
    private final ObjectNode call = JsonSupport.MAPPER.createObjectNode()
            .put("receiver", "producer-b").put("method", "GET").put("apiDataReceived", false);
    private final List<JsonNode> decisions = List.of(accepted, denial);

    @Test
    void requiresFreshReplacementAtThePlannedObservationTime() {
        OutageEvidence.checkRevocation(iam, decisions, audit, call);
        for (var invalid : List.of(iam.deepCopy().put("revision", 1), iam.deepCopy().put("cacheState", "hit"),
                iam.deepCopy().put("ageMillis", 30001), iam.deepCopy().put("propagationMillis", 999))) {
            assertThrows(AssertionError.class, () -> OutageEvidence.checkRevocation(invalid, decisions, audit, call));
        }
    }

    @Test
    void expiryAndInconsistentAuditAreNotRevocationEvidence() {
        assertThrows(AssertionError.class, () -> OutageEvidence.checkRevocation(iam, decisions,
                audit.deepCopy().put("reason", "expired"), call));
        denial.put("reason", "expired");
        audit.put("reason", "expired");
        assertThrows(AssertionError.class, () -> OutageEvidence.checkRevocation(iam, decisions, audit, call));
    }

    @Test
    void rejectsAnyPolicyDecisionOrPayloadAfterDenial() {
        var policy = denial.deepCopy().put("checkpoint", "producer.authorization");
        assertThrows(AssertionError.class, () -> OutageEvidence.checkRevocation(iam,
                List.of(accepted, denial, policy), audit, call));
        call.put("apiDataReceived", true);
        assertThrows(AssertionError.class, () -> OutageEvidence.checkRevocation(iam, decisions, audit, call));
    }
}
