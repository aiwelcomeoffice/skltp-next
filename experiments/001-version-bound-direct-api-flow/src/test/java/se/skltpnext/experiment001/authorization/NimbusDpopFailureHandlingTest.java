package se.skltpnext.experiment001.authorization;

import com.nimbusds.oauth2.sdk.dpop.verifiers.InvalidDPoPProofException;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NimbusDpopFailureHandlingTest {
    @Test
    void unexpectedVerifierErrorsAreNotCountedAsProofRejections() throws Exception {
        assertFalse(NimbusDpopGate.rejects(() -> {}));
        assertTrue(NimbusDpopGate.rejects(() -> { throw new InvalidDPoPProofException("synthetic rejection"); }));
        assertThrows(IllegalStateException.class,
                () -> NimbusDpopGate.rejects(() -> { throw new IllegalStateException("synthetic failure"); }));
    }
}
