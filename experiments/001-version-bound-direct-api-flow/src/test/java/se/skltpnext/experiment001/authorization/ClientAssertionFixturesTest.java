package se.skltpnext.experiment001.authorization;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.crypto.ECDSAVerifier;
import com.nimbusds.jose.crypto.MACVerifier;
import com.nimbusds.jwt.SignedJWT;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import se.skltpnext.experiment001.ExperimentConfig;
import se.skltpnext.experiment001.fixtures.ClientAssertionFixtures;
import java.net.URI;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import static org.junit.jupiter.api.Assertions.*;

class ClientAssertionFixturesTest {
    @TempDir Path temp;

    @Test
    void variantsHaveTheNamedDefectAndOtherwiseExpectedRelations() throws Exception {
        var material = CryptoMaterial.generate(temp);
        var endpoint = URI.create("https://localhost:443/token");
        var expected = Map.of("wrong-iss", "issuer", "wrong-sub", "subject", "wrong-audience", "audience",
                "missing-jti", "jti", "expired", "time", "not-yet-valid", "time",
                "bad-signature", "signature", "disallowed-algorithm", "algorithm");
        for (String variant : List.of("valid", "replayed-jti", "wrong-iss", "wrong-sub", "wrong-audience",
                "missing-jti", "expired", "not-yet-valid", "bad-signature", "disallowed-algorithm")) {
            String serialized = ClientAssertionFixtures.create(variant, endpoint, material, "fixture-jti");
            var jwt = SignedJWT.parse(serialized);
            if (!variant.equals("valid")) {
                assertTrue(se.skltpnext.experiment001.evidence.ClientAssertionFixtureOracle.valid(
                        serialized, variant, endpoint, material.clientAuthenticationKey().toPublicJWK()), variant);
                String wrongVariant = variant.equals("wrong-sub") ? "wrong-iss" : "wrong-sub";
                assertFalse(se.skltpnext.experiment001.evidence.ClientAssertionFixtureOracle.valid(
                        serialized, wrongVariant, endpoint, material.clientAuthenticationKey().toPublicJWK()), variant);
            }
            var claims = jwt.getJWTClaimsSet();
            String defect = expected.getOrDefault(variant, "none");
            assertEquals(!defect.equals("issuer"), ExperimentConfig.CLIENT_ID.equals(claims.getIssuer()), variant);
            assertEquals(!defect.equals("subject"), ExperimentConfig.CLIENT_ID.equals(claims.getSubject()), variant);
            assertEquals(!defect.equals("audience"), List.of(endpoint.toString()).equals(claims.getAudience()), variant);
            assertEquals(!defect.equals("jti"), "fixture-jti".equals(claims.getJWTID()), variant);
            assertEquals(!defect.equals("algorithm"), JWSAlgorithm.ES256.equals(jwt.getHeader().getAlgorithm()), variant);
            if (defect.equals("algorithm")) {
                assertTrue(jwt.verify(new MACVerifier(new byte[32])), variant);
            } else {
                assertEquals(!defect.equals("signature"), jwt.verify(new ECDSAVerifier(material.clientAuthenticationKey().toECPublicKey())), variant);
            }
            Instant now = Instant.now();
            assertEquals(variant.equals("expired"), claims.getExpirationTime().toInstant().isBefore(now.minusSeconds(2)), variant);
            assertEquals(variant.equals("not-yet-valid"), claims.getNotBeforeTime().toInstant().isAfter(now.plusSeconds(2)), variant);
        }
        assertThrows(IllegalArgumentException.class,
                () -> ClientAssertionFixtures.create("unregistered-variant", endpoint, material));
    }
}
