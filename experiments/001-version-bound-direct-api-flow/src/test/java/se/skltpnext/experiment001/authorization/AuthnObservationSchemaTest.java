package se.skltpnext.experiment001.authorization;

import org.junit.jupiter.api.Test;
import se.skltpnext.experiment001.evidence.JsonSupport;
import java.util.Map;
import static org.junit.jupiter.api.Assertions.*;

class AuthnObservationSchemaTest {
    private static final String SCHEMA = "experiment-001/schemas/authn-validation-phase-7.schema.json";

    @Test
    void acceptsOnlyAllowlistedCategoriesAndFields() {
        var valid = JsonSupport.MAPPER.valueToTree(Map.of(
                "runId", "synthetic-run", "scenarioId", "E001-AUTHN-001", "category", "signature",
                "requestRef", "AUTHN-00000000-0000-0000-0000-000000000001"));
        assertDoesNotThrow(() -> JsonSupport.validateResource(SCHEMA, valid, "authn"));
        var injected = valid.deepCopy();
        ((com.fasterxml.jackson.databind.node.ObjectNode) injected).put("client_assertion", "synthetic-secret");
        assertThrows(IllegalArgumentException.class, () -> JsonSupport.validateResource(SCHEMA, injected, "authn"));
        var wrongCategory = valid.deepCopy();
        ((com.fasterxml.jackson.databind.node.ObjectNode) wrongCategory).put("category", "forged");
        assertThrows(IllegalArgumentException.class, () -> JsonSupport.validateResource(SCHEMA, wrongCategory, "authn"));
        var missing = valid.deepCopy();
        ((com.fasterxml.jackson.databind.node.ObjectNode) missing).remove("category");
        assertThrows(IllegalArgumentException.class, () -> JsonSupport.validateResource(SCHEMA, missing, "authn"));
    }
}
