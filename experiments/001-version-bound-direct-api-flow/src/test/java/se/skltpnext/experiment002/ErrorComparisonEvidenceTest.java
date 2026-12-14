package se.skltpnext.experiment002;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;
import se.skltpnext.experiment001.evidence.JsonSupport;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ErrorComparisonEvidenceTest {
    private final ObjectNode iam = JsonSupport.MAPPER.createObjectNode()
            .put("revision", 1).put("cacheState", "source-unavailable")
            .put("ageMillis", 30000).put("cacheAgeMillis", 25000);
    private final ObjectNode valid = JsonSupport.MAPPER.createObjectNode()
            .put("checkpoint", "metadata.iam").put("result", "allow").put("reason", "valid");
    private final ObjectNode denied = JsonSupport.MAPPER.createObjectNode()
            .put("checkpoint", "producer.token-validation").put("category", "token_validation")
            .put("result", "deny").put("reason", "bad-signature");
    private final ObjectNode call = JsonSupport.MAPPER.createObjectNode()
            .put("receiver", "producer-b").put("method", "GET").put("apiDataReceived", false);
    private final ObjectNode error = JsonSupport.MAPPER.createObjectNode()
            .put("variantId", "bad-signature").put("status", 401).put("challengeClass", "dpop-invalid-token")
            .put("problemType", "urn:skltp-next:experiment-001:error:invalid-token");
    private final List<JsonNode> events = List.of(valid, denied);

    @Test
    void rejectsWrongCauseFurtherDecisionOrPayload() {
        OutageEvidence.checkInvalidSignature(iam, events, call);
        assertThrows(AssertionError.class, () -> OutageEvidence.checkInvalidSignature(
                iam, List.of(valid, denied.deepCopy().put("reason", "expired")), call));
        assertThrows(AssertionError.class, () -> OutageEvidence.checkInvalidSignature(
                iam, List.of(valid, denied, valid.deepCopy().put("checkpoint", "producer.authorization")), call));
        call.put("apiDataReceived", true);
        assertThrows(AssertionError.class, () -> OutageEvidence.checkInvalidSignature(iam, events, call));
    }

    @Test
    void rejectsMismatchedChallengeAndWrongProblemEvenWhenStatusMatches() {
        var row = OutageEvidence.compareError(error, "dpop-invalid-token", iam, events, List.of(), call);
        assertEquals(List.of(), row.get("auditReasons"));
        assertThrows(AssertionError.class, () -> OutageEvidence.compareError(
                error, "bearer-invalid-token", iam, events, List.of(), call));
        error.put("challengeClass", "bearer-invalid-token");
        assertThrows(AssertionError.class, () -> OutageEvidence.compareError(
                error, "bearer-invalid-token", iam, events, List.of(), call));
        error.put("challengeClass", "dpop-invalid-token").put("problemType", "urn:skltp-next:experiment-001:error:sender-constraint");
        assertThrows(AssertionError.class, () -> OutageEvidence.compareError(
                error, "dpop-invalid-token", iam, events, List.of(), call));
    }
}
