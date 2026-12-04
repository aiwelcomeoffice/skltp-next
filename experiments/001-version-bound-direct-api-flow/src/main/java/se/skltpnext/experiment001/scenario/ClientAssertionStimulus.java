package se.skltpnext.experiment001.scenario;

import com.fasterxml.jackson.databind.JsonNode;
import se.skltpnext.experiment001.ExperimentConfig;
import se.skltpnext.experiment001.authorization.CryptoMaterial;
import se.skltpnext.experiment001.authorization.TlsMaterial;
import se.skltpnext.experiment001.evidence.JsonSupport;
import se.skltpnext.experiment001.fixtures.ClientAssertionFixtures;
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
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Runs one isolated AUTHN stimulus and returns only safe observations, not credentials. */
public final class ClientAssertionStimulus {
    private static final Set<String> VARIANTS = Set.of("replayed-jti", "wrong-iss", "wrong-sub", "wrong-audience",
            "expired", "not-yet-valid", "bad-signature", "disallowed-algorithm", "missing-jti");
    public static Set<String> variants() { return VARIANTS; }
    private final Path root;
    private final String run;

    public ClientAssertionStimulus(Path root, String run) { this.root = root; this.run = run; }

    public Observation run(String variant) throws Exception {
        if (!VARIANTS.contains(variant)) throw new IllegalArgumentException("Unknown AUTHN variant");
        new ReleaseValidator().validate();
        new ScenarioEngine(root, run).reset();
        var canaries = new se.skltpnext.experiment001.evidence.CanaryRegistry(root.resolve("private"));
        for (String type : se.skltpnext.experiment001.evidence.ObservationScanner.CLASSES)
            canaries.newValue(type);
        var discovery = new MetadataStores(root).discover();
        URI endpoint = discovery.tokenEndpoint();
        var material = CryptoMaterial.load(root);
        var client = HttpClient.newBuilder().sslContext(TlsMaterial.clientContext(root))
                .connectTimeout(Duration.ofMillis(300)).build();
        String assertion = ClientAssertionFixtures.create(variant, endpoint, material);
        boolean registeredKeyMatches = material.clientAuthenticationKey().computeThumbprint()
                .equals(discovery.clientAuthenticationPublicKey().computeThumbprint());
        boolean fixtureValid = registeredKeyMatches && se.skltpnext.experiment001.evidence.ClientAssertionFixtureOracle.valid(
                assertion, variant, endpoint, discovery.clientAuthenticationPublicKey());
        String initialRef = variant.equals("replayed-jti") ? reference() : null;
        Response initial = initialRef == null ? null : send(client, endpoint, assertion, initialRef, false);
        Path channel = root.resolve("events/telemetry/authn-validation.jsonl");
        long before = Files.exists(channel) ? Files.readAllLines(channel).size() : 0;
        Path decisions = root.resolve("events/telemetry/decisions.jsonl");
        int decisionsBefore = Files.exists(decisions) ? Files.readAllLines(decisions).size() : 0;
        String requestRef = reference();
        Response negative = send(client, endpoint, assertion, requestRef, true);
        List<String> rows = Files.exists(channel) ? Files.readAllLines(channel) : List.of();
        String category = null;
        if (rows.size() == before + 1) {
            JsonNode row = JsonSupport.MAPPER.readTree(rows.getLast());
            JsonSupport.validateResource("experiment-001/schemas/authn-validation-phase-7.schema.json", row, "AUTHN observation");
            if (run.equals(row.path("runId").asText()) && requestRef.equals(row.path("requestRef").asText()))
                category = row.path("category").asText();
        }
        List<String> decisionRows = Files.exists(decisions) ? Files.readAllLines(decisions) : List.of();
        int authDenials = 0;
        int tokenIssuances = 0;
        if (decisionRows.size() < decisionsBefore) throw new IllegalStateException("Decision channel truncated");
        for (String line : decisionRows.subList(decisionsBefore, decisionRows.size())) {
            JsonNode decision = JsonSupport.MAPPER.readTree(line);
            if (!run.equals(decision.path("runId").asText())
                    || !"E001-AUTHN-001".equals(decision.path("scenarioId").asText())
                    || !"authorization-server".equals(decision.path("component").asText())
                    || !requestRef.equals(decision.path("variantId").asText())) continue;
            if ("authorization-server.client-authentication".equals(decision.path("checkpoint").asText())
                    && "deny".equals(decision.path("result").asText())) authDenials++;
            if ("authorization-server.token-issuance".equals(decision.path("checkpoint").asText())) tokenIssuances++;
        }
        String recoveryRef = reference();
        Response recovery = send(client, endpoint, ClientAssertionFixtures.create("valid", endpoint, material), recoveryRef, false);
        return new Observation(variant, fixtureValid, requestRef, initialRef, recoveryRef, initial == null ? null : initial.status(),
                initial == null ? null : initial.hasToken(), negative.status(),
                negative.hasToken(), category, authDenials, tokenIssuances, recovery.status(), recovery.hasToken());
    }

    private Response send(HttpClient client, URI endpoint, String assertion, String requestRef, boolean captureNegative) throws Exception {
        String body = "grant_type=client_credentials&scope=" + encode(ExperimentConfig.SCOPE_READ)
                + "&client_assertion_type=" + encode("urn:ietf:params:oauth:client-assertion-type:jwt-bearer")
                + "&client_assertion=" + encode(assertion);
        var response = client.send(HttpRequest.newBuilder(endpoint).timeout(Duration.ofMillis(300))
                .header("Content-Type", "application/x-www-form-urlencoded")
                .header("X-Experiment-Scenario", "E001-AUTHN-001")
                .header("X-Experiment-Variant", requestRef)
                .header("X-Experiment-Authn-Observation", "extended")
                .POST(HttpRequest.BodyPublishers.ofString(body)).build(), HttpResponse.BodyHandlers.ofString());
        if (captureNegative) {
            // Negative HTTP bytes stay private until independently scanned, even on unexpected success.
            Path capture = root.resolve("private/authn-responses").resolve(requestRef + ".txt");
            Files.createDirectories(capture.getParent());
            Files.writeString(capture, response.statusCode() + "\n" + response.body(), StandardCharsets.UTF_8,
                    java.nio.file.StandardOpenOption.CREATE_NEW);
        }
        return new Response(response.statusCode(), JsonSupport.MAPPER.readTree(response.body()).has("access_token"));
    }

    private static String reference() { return "AUTHN-" + UUID.randomUUID(); }
    private static String encode(String value) { return URLEncoder.encode(value, StandardCharsets.UTF_8); }
    private record Response(int status, boolean hasToken) { }
    public record Observation(String variant, boolean fixtureValid, String requestRef, String initialRef, String recoveryRef,
                              Integer initialStatus, Boolean initialHasToken, int negativeStatus,
                              boolean negativeHasToken, String category, int authDenials, int tokenIssuances,
                              int recoveryStatus, boolean recoveryHasToken) { }
}
