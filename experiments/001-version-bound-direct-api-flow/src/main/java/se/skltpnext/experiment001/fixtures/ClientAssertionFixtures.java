package se.skltpnext.experiment001.fixtures;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.ECDSASigner;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import se.skltpnext.experiment001.ExperimentConfig;
import se.skltpnext.experiment001.authorization.CryptoMaterial;

import java.net.URI;
import java.time.Instant;
import java.util.Date;
import java.util.Set;
import java.util.UUID;

/** Synthetic, isolated assertion defects for the E001-AUTHN-001 experiment. */
public final class ClientAssertionFixtures {
    private static final Set<String> VARIANTS = Set.of("valid", "replayed-jti", "wrong-iss", "wrong-sub",
            "wrong-audience", "expired", "not-yet-valid", "bad-signature", "disallowed-algorithm", "missing-jti");
    private ClientAssertionFixtures() { }

    public static String create(String variant, URI endpoint, CryptoMaterial material) throws Exception {
        return create(variant, endpoint, material, "E001-ASSERTION-" + UUID.randomUUID());
    }

    public static String create(String variant, URI endpoint, CryptoMaterial material, String jti) throws Exception {
        if (!VARIANTS.contains(variant)) throw new IllegalArgumentException("Unknown assertion fixture");
        Instant now = Instant.now();
        var claims = new JWTClaimsSet.Builder()
                .issuer(variant.equals("wrong-iss") ? "unregistered-client" : ExperimentConfig.CLIENT_ID)
                .subject(variant.equals("wrong-sub") ? "unregistered-client" : ExperimentConfig.CLIENT_ID)
                .audience(variant.equals("wrong-audience") ? "https://invalid.example/token" : endpoint.toString())
                .issueTime(Date.from(now.minusSeconds(variant.equals("expired") ? 45 : 1)))
                .notBeforeTime(Date.from(now.plusSeconds(variant.equals("not-yet-valid") ? 15 : variant.equals("expired") ? -45 : -2)))
                .expirationTime(Date.from(now.plusSeconds(variant.equals("expired") ? -15 : ExperimentConfig.ASSERTION_SECONDS)));
        if (!variant.equals("missing-jti")) claims.jwtID(jti);
        boolean disallowed = variant.equals("disallowed-algorithm");
        var jwt = new SignedJWT(new JWSHeader.Builder(disallowed ? JWSAlgorithm.HS256 : JWSAlgorithm.ES256)
                .keyID(material.clientAuthenticationKey().getKeyID()).build(), claims.build());
        if (disallowed) jwt.sign(new MACSigner(new byte[32]));
        else jwt.sign(new ECDSASigner(material.clientAuthenticationKey()));
        String serialized = jwt.serialize();
        return variant.equals("bad-signature") ? SignedJwtFaults.badSignature(serialized) : serialized;
    }
}
