package se.skltpnext.experiment001.scenario;

import com.fasterxml.jackson.databind.JsonNode;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.crypto.ECDSAVerifier;
import com.nimbusds.jose.jwk.Curve;
import com.nimbusds.jose.jwk.ECKey;
import com.nimbusds.jose.jwk.gen.ECKeyGenerator;
import com.nimbusds.jwt.SignedJWT;
import com.nimbusds.oauth2.sdk.dpop.DefaultDPoPProofFactory;
import com.nimbusds.oauth2.sdk.id.JWTID;
import com.nimbusds.oauth2.sdk.token.DPoPAccessToken;
import se.skltpnext.experiment001.ExperimentConfig;
import se.skltpnext.experiment001.authorization.CryptoMaterial;
import se.skltpnext.experiment001.authorization.TlsMaterial;
import se.skltpnext.experiment001.evidence.CanaryRegistry;
import se.skltpnext.experiment001.evidence.JsonSupport;
import se.skltpnext.experiment001.fixtures.ClientAssertionFixtures;
import se.skltpnext.experiment001.fixtures.SignedJwtFaults;
import se.skltpnext.experiment001.metadata.MetadataStores;
import se.skltpnext.experiment001.release.ReleaseValidator;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Synthetic endpoint-bound stimuli; raw credentials and responses remain private. */
public final class DpopStimulus {
    private static final Set<String> VARIANTS = Set.of(
            "token-missing", "token-bad-signature", "token-disallowed-algorithm", "token-wrong-htm",
            "token-wrong-htu", "token-invalid-time", "token-replayed-jti", "resource-missing",
            "resource-bad-signature", "resource-disallowed-algorithm", "resource-wrong-key",
            "resource-wrong-ath", "resource-wrong-htm", "resource-wrong-htu", "resource-invalid-time",
            "resource-replayed-jti", "resource-dpop-token-as-bearer", "resource-bearer-token-as-dpop");
    public static Set<String> variants() { return VARIANTS; }
    private final Path root;
    private final String run;
    public DpopStimulus(Path root, String run) { this.root = root; this.run = run; }

    public Observation run(String variant) throws Exception {
        if (!VARIANTS.contains(variant)) throw new IllegalArgumentException("Unknown DPoP variant");
        new ReleaseValidator().validate();
        new ScenarioEngine(root, run).reset();
        CanaryRegistry canaries = new CanaryRegistry(root.resolve("private"));
        for (String type : se.skltpnext.experiment001.evidence.ObservationScanner.CLASSES) canaries.newValue(type);
        var discovery = new MetadataStores(root).discover();
        URI tokenUri = discovery.tokenEndpoint();
        URI resourceUri = ExperimentConfig.resourceUri(discovery.producerEndpoint());
        CryptoMaterial material = CryptoMaterial.load(root);
        HttpClient client = HttpClient.newBuilder().sslContext(TlsMaterial.clientContext(root))
                .connectTimeout(Duration.ofMillis(300)).build();
        String request = ref(), recovery = ref();
        String initial = variant.endsWith("replayed-jti") ? ref() : null;
        int initialStatus = 0;
        boolean initialExpected = initial == null;
        HttpResponse<String> negative;
        boolean tokenEndpoint = variant.startsWith("token-");
        String proof = null;
        String token = null;
        boolean fixtureValid;
        String scheme = tokenEndpoint ? "none" : "DPoP";
        String tokenType = "none";
        if (tokenEndpoint) {
            proof = proof(variant, tokenUri, null, material.dpopKey());
            fixtureValid = se.skltpnext.experiment001.evidence.DpopFixtureOracle.valid(variant, tokenUri, null, material.dpopKey(), proof);
            persistFixture(request, variant, tokenUri, null, material.dpopKey(), proof);
            if (initial != null) {
                var first = tokenRequest(client, tokenUri, material, proof, initial, true);
                initialStatus = first.statusCode();
                initialExpected = initialStatus == 200 && isBound(first.body());
            }
            negative = tokenRequest(client, tokenUri, material, proof, request, initial != null);
            JsonNode body = JsonSupport.MAPPER.readTree(negative.body());
            boolean hasToken = body.has("access_token");
            boolean bound = hasToken && isBound(negative.body());
            tokenType = hasToken ? body.path("token_type").asText("unknown") : "none";
            persistPrivateResponse(request, negative);
            // Bearer issuance without a DPoP proof is an intentional core control.
            boolean expectedMissing = variant.equals("token-missing");
            boolean outcome = expectedMissing ? negative.statusCode() == 200 && hasToken && !bound && "Bearer".equals(tokenType)
                    : negative.statusCode() == 401 && !hasToken;
            var recovered = tokenRequest(client, tokenUri, material,
                    proof("valid", tokenUri, null, material.dpopKey()), recovery, false);
            return new Observation(variant, "token", request, initial, recovery, scheme, tokenType,
                    fixtureValid, initialExpected, initialStatus, negative.statusCode(), hasToken, bound,
                    outcome, recovered.statusCode(), isBound(recovered.body()));
        }
        boolean bearerToken = variant.equals("resource-bearer-token-as-dpop");
        var tokenResponse = tokenRequest(client, tokenUri, material,
                bearerToken ? null : proof("valid", tokenUri, null, material.dpopKey()), ref(), false);
        if (tokenResponse.statusCode() != 200) throw new IllegalStateException("Token setup failed");
        JsonNode issued = JsonSupport.MAPPER.readTree(tokenResponse.body());
        token = issued.required("access_token").asText();
        String recoveryToken = token;
        ECKey resourceKey = material.dpopKey();
        if (variant.equals("resource-disallowed-algorithm")) {
            // Keep the key binding valid while isolating the disallowed ES384 algorithm.
            // The synthetic AS signing key is private to this local experiment.
            resourceKey = new ECKeyGenerator(Curve.P_384).generate();
            canaries.register("private_key", resourceKey.toJSONString());
            canaries.register("private_key", resourceKey.getD().toString());
            SignedJWT original = SignedJWT.parse(token);
            var claims = new com.nimbusds.jwt.JWTClaimsSet.Builder(original.getJWTClaimsSet())
                    .claim("cnf", java.util.Map.of("jkt", resourceKey.computeThumbprint().toString())).build();
            SignedJWT alternate = new SignedJWT(original.getHeader(), claims);
            alternate.sign(new com.nimbusds.jose.crypto.ECDSASigner(material.authorizationServerSigningKey()));
            token = alternate.serialize();
        }
        tokenType = issued.required("token_type").asText();
        canaries.register("access_token", token);
        boolean bound = isBound(tokenResponse.body());
        if (bearerToken == bound) throw new IllegalStateException("Unexpected token binding");
        if (variant.equals("resource-dpop-token-as-bearer")) scheme = "Bearer";
        proof = proof(variant, resourceUri, token, resourceKey);
        fixtureValid = se.skltpnext.experiment001.evidence.DpopFixtureOracle.valid(variant, resourceUri, token, resourceKey, proof);
        persistFixture(request, variant, resourceUri, token, resourceKey, proof);
        if (initial != null) {
            var first = resourceRequest(client, resourceUri, token, scheme, proof, initial, true);
            initialStatus = first.statusCode();
            initialExpected = initialStatus == 200;
        }
        negative = resourceRequest(client, resourceUri, token, scheme, proof, request, initial != null);
        persistPrivateResponse(request, negative);
        var recovered = resourceRequest(client, resourceUri, recoveryToken, bearerToken ? "Bearer" : "DPoP",
                bearerToken ? null : proof("valid", resourceUri, recoveryToken, material.dpopKey()), recovery, false);
        return new Observation(variant, "resource", request, initial, recovery, scheme, tokenType,
                fixtureValid, initialExpected, initialStatus, negative.statusCode(), false, bound,
                negative.statusCode() == 401, recovered.statusCode(), recovered.statusCode() == 200);
    }

    private String proof(String variant, URI uri, String token, ECKey boundKey) throws Exception {
        if (variant.endsWith("missing") || variant.equals("resource-dpop-token-as-bearer")) return null;
        ECKey key = boundKey;
        JWSAlgorithm alg = JWSAlgorithm.ES256;
        if (variant.endsWith("disallowed-algorithm")) {
            key = token == null ? new ECKeyGenerator(Curve.P_384).generate() : boundKey;
            alg = JWSAlgorithm.ES384;
        } else if (variant.endsWith("wrong-key")) key = new ECKeyGenerator(Curve.P_256).generate();
        boolean resource = token != null;
        String method = resource ? "GET" : "POST";
        if (variant.endsWith("wrong-htm")) method = resource ? "POST" : "GET";
        URI target = variant.endsWith("wrong-htu") ? uri.resolve("/wrong-endpoint") : uri;
        Date time = Date.from(Instant.now().minusSeconds(variant.endsWith("invalid-time") ? 60 : 0));
        DPoPAccessToken access = resource ? new DPoPAccessToken(
                variant.endsWith("wrong-ath") ? "synthetic-other-token" : token) : null;
        String serialized = new DefaultDPoPProofFactory(key, alg).createDPoPJWT(
                new JWTID("E001-DPOP-" + UUID.randomUUID()), method, target, time, access).serialize();
        if (variant.endsWith("bad-signature")) serialized = SignedJwtFaults.badSignature(serialized);
        new CanaryRegistry(root.resolve("private")).register("dpop_proof", serialized);
        return serialized;
    }

    private HttpResponse<String> tokenRequest(HttpClient client, URI uri, CryptoMaterial material,
                                               String proof, String requestRef, boolean observeReplay) throws Exception {
        String assertion = ClientAssertionFixtures.create("valid", uri, material);
        new CanaryRegistry(root.resolve("private")).register("client_assertion", assertion);
        String body = "grant_type=client_credentials&scope=" + encode(ExperimentConfig.SCOPE_READ)
                + "&client_assertion_type=" + encode("urn:ietf:params:oauth:client-assertion-type:jwt-bearer")
                + "&client_assertion=" + encode(assertion);
        var builder = HttpRequest.newBuilder(uri).timeout(Duration.ofMillis(300))
                .header("Content-Type", "application/x-www-form-urlencoded")
                .header("X-Experiment-Scenario", "E001-DPOP-001").header("X-Experiment-Variant", requestRef)
                .POST(HttpRequest.BodyPublishers.ofString(body));
        if (proof != null) builder.header("DPoP", proof);
        var response = send(client, builder.build(), observeReplay);
        JsonNode json = JsonSupport.MAPPER.readTree(response.body());
        if (json.has("access_token")) new CanaryRegistry(root.resolve("private")).register("access_token", json.get("access_token").asText());
        return response;
    }
    private HttpResponse<String> resourceRequest(HttpClient client, URI uri, String token, String scheme,
                                                  String proof, String requestRef, boolean observeReplay) throws Exception {
        var builder = HttpRequest.newBuilder(uri).timeout(Duration.ofMillis(300)).GET()
                .header("Accept", "application/json").header("Authorization", scheme + " " + token)
                .header("X-Experiment-Scenario", "E001-DPOP-001").header("X-Experiment-Variant", requestRef);
        if (proof != null) builder.header("DPoP", proof);
        return send(client, builder.build(), observeReplay);
    }
    private HttpResponse<String> send(HttpClient client, HttpRequest request, boolean observeReplay) throws Exception {
        if (observeReplay) {
            var headers = request.headers();
            String ref = headers.firstValue("X-Experiment-Variant").orElseThrow();
            var replay = JsonSupport.MAPPER.createObjectNode()
                    .put("requestRef", ref)
                    .put("proof", headers.firstValue("DPoP").orElseThrow())
                    .put("uri", request.uri().toString())
                    .put("method", request.method())
                    .put("sentAt", Instant.now().toString());
            Path attempt = root.resolve("private/dpop-replay").resolve(ref + ".json");
            Files.createDirectories(attempt.getParent());
            Files.writeString(attempt, JsonSupport.compact(replay), StandardCharsets.UTF_8,
                    java.nio.file.StandardOpenOption.CREATE_NEW);
        }
        return client.send(request, HttpResponse.BodyHandlers.ofString());
    }

    private void persistFixture(String ref, String variant, URI uri, String token, ECKey key, String proof) throws Exception {
        var fixture = JsonSupport.MAPPER.createObjectNode();
        fixture.put("variant", variant); fixture.put("uri", uri.toString());
        fixture.put("observedAt", Instant.now().toString());
        if (token == null) fixture.putNull("token"); else fixture.put("token", token);
        if (proof == null) fixture.putNull("proof"); else fixture.put("proof", proof);
        fixture.set("key", JsonSupport.MAPPER.readTree(key.toPublicJWK().toJSONString()));
        Path path = root.resolve("private/dpop-fixtures").resolve(ref + ".json");
        Files.createDirectories(path.getParent());
        Files.writeString(path, JsonSupport.compact(fixture), StandardCharsets.UTF_8,
                java.nio.file.StandardOpenOption.CREATE_NEW);
    }

    private void persistPrivateResponse(String ref, HttpResponse<String> response) throws Exception {
        Path path = root.resolve("private/dpop-responses").resolve(ref + ".txt");
        Files.createDirectories(path.getParent());
        Files.writeString(path, response.statusCode() + "\n" + response.body(), StandardCharsets.UTF_8,
                java.nio.file.StandardOpenOption.CREATE_NEW);
    }
    private static boolean isBound(String response) throws Exception {
        JsonNode json = JsonSupport.MAPPER.readTree(response);
        return json.has("access_token") && SignedJWT.parse(json.required("access_token").asText())
                .getJWTClaimsSet().getClaim("cnf") != null;
    }
    private static String ref() { return "DPOP-" + UUID.randomUUID(); }
    private static String encode(String s) { return URLEncoder.encode(s, StandardCharsets.UTF_8); }
    public record Observation(String variant, String endpoint, String requestRef, String initialRef, String recoveryRef,
                              String scheme, String tokenType, boolean fixtureValid, boolean initialExpected,
                              int initialStatus, int negativeStatus, boolean negativeHasToken, boolean boundToken,
                              boolean expectedHttp, int recoveryStatus, boolean recoverySuccess) { }
}
