package se.skltpnext.experiment001.contract;

import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;
import se.skltpnext.experiment001.evidence.JsonSupport;
import se.skltpnext.experiment001.release.ExperimentRelease;

import static org.junit.jupiter.api.Assertions.*;

class MediaContractTest {
    private static final String PROBLEM = """
            {"type":"urn:skltp-next:experiment-001:error:unsupported-media-type",
             "status":415,"title":"Unsupported Media Type"}
            """;

    @Test
    void onlyAdds415ToTheExistingOperation() {
        var original = JsonSupport.readResource(ExperimentRelease.CORE.contract());
        var revised = JsonSupport.readResource(ExperimentRelease.MEDIA.contract());
        ((ObjectNode) revised.required("info")).put("version", "1.0.0");
        var responses = (ObjectNode) revised.required("paths").required("/synthetic-records/{recordId}")
                .required("get").required("responses");
        assertNotNull(responses.remove("415"));
        assertEquals(original, revised);
        assertThrows(IllegalArgumentException.class, () -> ExperimentRelease.select("1.0.2"));
    }

    @Test
    void validatesProblemTypeStatusAndMediaAgainstTheSelectedContract() {
        var old = new ContractValidators();
        var current = new ContractValidators(ExperimentRelease.MEDIA);
        assertEquals("pass", current.validateStructure().result());
        assertFalse(current.bindVersion("1.0.0").passed());
        assertFalse(old.bindVersion("1.0.1").passed());
        assertFalse(old.documentedProblemType(415, PROBLEM));
        assertTrue(current.documentedProblemType(415, PROBLEM));
        for (String role : java.util.List.of("provider", "consumer")) {
            assertFalse(old.observeResponse(role, 415, "application/problem+json", PROBLEM).passed());
            assertTrue(current.observeResponse(role, 415, "application/problem+json", PROBLEM).passed());
            assertFalse(current.observeResponse(role, 415, "application/json", PROBLEM).passed());
            assertFalse(current.observeResponse(role, 415, "application/problem+json", PROBLEM.replace("415", "406")).passed());
            assertFalse(current.observeResponse(role, 415, "application/problem+json",
                    PROBLEM.replace("unsupported-media-type", "not-acceptable")).passed());
            assertFalse(current.observeResponse(role, 418, "application/problem+json", PROBLEM).passed());
        }
    }
}
