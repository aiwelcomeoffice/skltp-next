package se.skltpnext.experiment001.evidence;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.crypto.ECDSAVerifier;
import com.nimbusds.jose.jwk.ECKey;
import com.nimbusds.jwt.SignedJWT;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Instant;

/** Checks the materialized private proof rather than trusting its variant label. */
public final class DpopFixtureOracle {
    private DpopFixtureOracle() { }
    public static boolean valid(String variant, URI uri, String token, ECKey boundKey, String proof) {
        return valid(variant, uri, token, boundKey, proof, Instant.now());
    }

    public static boolean valid(String variant, URI uri, String token, ECKey boundKey, String proof, Instant observedAt) {
        try {
            if (variant.endsWith("missing") || variant.equals("resource-dpop-token-as-bearer")) return proof == null;
            SignedJWT parsed = SignedJWT.parse(proof);
            ECKey publicKey = parsed.getHeader().getJWK().toECKey();
            var claims = parsed.getJWTClaimsSet();
            boolean signature = parsed.verify(new ECDSAVerifier(publicKey));
            boolean keyMatches = publicKey.computeThumbprint().equals(boundKey.computeThumbprint());
            boolean methodMatches = (token == null ? "POST" : "GET").equals(claims.getStringClaim("htm"));
            boolean uriMatches = uri.toString().equals(claims.getStringClaim("htu"));
            boolean fresh = Math.abs(observedAt.getEpochSecond() - claims.getIssueTime().toInstant().getEpochSecond()) <= 5;
            boolean algMatches = JWSAlgorithm.ES256.equals(parsed.getHeader().getAlgorithm());
            boolean hashMatches = token == null ? claims.getClaim("ath") == null
                    : java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(
                            java.security.MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.US_ASCII)))
                            .equals(claims.getStringClaim("ath"));
            return signature == !variant.endsWith("bad-signature")
                    && algMatches == !variant.endsWith("disallowed-algorithm")
                    && keyMatches == !(variant.endsWith("wrong-key") || variant.equals("token-disallowed-algorithm"))
                    && methodMatches == !variant.endsWith("wrong-htm")
                    && uriMatches == !variant.endsWith("wrong-htu")
                    && fresh == !variant.endsWith("invalid-time")
                    && hashMatches == !variant.endsWith("wrong-ath") && claims.getJWTID() != null;
        } catch (Exception e) { return false; }
    }

}
