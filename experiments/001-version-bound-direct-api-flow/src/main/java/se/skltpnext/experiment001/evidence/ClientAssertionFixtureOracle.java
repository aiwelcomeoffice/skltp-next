package se.skltpnext.experiment001.evidence;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.crypto.ECDSAVerifier;
import com.nimbusds.jose.crypto.MACVerifier;
import com.nimbusds.jose.jwk.ECKey;
import com.nimbusds.jwt.SignedJWT;
import se.skltpnext.experiment001.ExperimentConfig;
import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Set;

/** Checks the materialized synthetic input privately; no claims or credential leave this method. */
public final class ClientAssertionFixtureOracle {
    private static final Set<String> VARIANTS = Set.of("replayed-jti", "wrong-iss", "wrong-sub", "wrong-audience",
            "expired", "not-yet-valid", "bad-signature", "disallowed-algorithm", "missing-jti");
    private ClientAssertionFixtureOracle() { }

    public static boolean valid(String assertion, String variant, URI endpoint, ECKey registeredPublicKey) {
        try {
            if (!VARIANTS.contains(variant)) return false;
            SignedJWT signed = SignedJWT.parse(assertion);
            if (!Set.of("alg", "kid").equals(signed.getHeader().toJSONObject().keySet())
                    || !registeredPublicKey.getKeyID().equals(signed.getHeader().getKeyID())) return false;
            var claims = signed.getJWTClaimsSet();
            Set<String> required = variant.equals("missing-jti")
                    ? Set.of("iss", "sub", "aud", "iat", "nbf", "exp")
                    : Set.of("iss", "sub", "aud", "iat", "nbf", "exp", "jti");
            if (!required.equals(claims.getClaims().keySet())) return false;
            String issuer = variant.equals("wrong-iss") ? "unregistered-client" : ExperimentConfig.CLIENT_ID;
            String subject = variant.equals("wrong-sub") ? "unregistered-client" : ExperimentConfig.CLIENT_ID;
            String audience = variant.equals("wrong-audience") ? "https://invalid.example/token" : endpoint.toString();
            if (!issuer.equals(claims.getIssuer()) || !subject.equals(claims.getSubject())
                    || !List.of(audience).equals(claims.getAudience())) return false;
            String jti = claims.getJWTID();
            if (variant.equals("missing-jti") ? jti != null : jti == null || jti.isBlank()) return false;
            if (claims.getIssueTime() == null || claims.getNotBeforeTime() == null || claims.getExpirationTime() == null) return false;
            Instant now = Instant.now();
            Instant issued = claims.getIssueTime().toInstant();
            Instant notBefore = claims.getNotBeforeTime().toInstant();
            Instant expires = claims.getExpirationTime().toInstant();
            long lifetime = Duration.between(issued, expires).getSeconds();
            if (lifetime < 1 || lifetime > ExperimentConfig.ASSERTION_SECONDS + 1 || !notBefore.isBefore(expires)
                    || issued.isAfter(now.plusSeconds(2))) return false;
            if (variant.equals("expired")) {
                if (!expires.isBefore(now.minusSeconds(2))) return false;
            } else if (!expires.isAfter(now.plusSeconds(2))) return false;
            if (variant.equals("not-yet-valid")) {
                if (!notBefore.isAfter(now.plusSeconds(2))) return false;
            } else if (notBefore.isAfter(now.plusSeconds(2))) return false;
            if (variant.equals("disallowed-algorithm"))
                return JWSAlgorithm.HS256.equals(signed.getHeader().getAlgorithm()) && signed.verify(new MACVerifier(new byte[32]));
            if (!JWSAlgorithm.ES256.equals(signed.getHeader().getAlgorithm())) return false;
            boolean verified = signed.verify(new ECDSAVerifier(registeredPublicKey.toECPublicKey()));
            return variant.equals("bad-signature") ? !verified : verified;
        } catch (Exception e) { return false; }
    }
}
