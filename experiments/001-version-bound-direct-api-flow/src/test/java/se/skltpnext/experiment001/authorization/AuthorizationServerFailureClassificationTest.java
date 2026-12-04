package se.skltpnext.experiment001.authorization;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;
import se.skltpnext.experiment001.ExperimentConfig;
import se.skltpnext.experiment001.cli.RuntimeEnvironment;
import se.skltpnext.experiment001.evidence.JsonSupport;
import se.skltpnext.experiment001.fixtures.ClientAssertionFixtures;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

class AuthorizationServerFailureClassificationTest {
    @TempDir Path temp;
    @Test @Timeout(120)
    void separatesProofFailureFromUnexpectedInternalFailure() throws Exception {
        Path root = temp.resolve("runtime");
        var material = CryptoMaterial.generate(root); TlsMaterial.generate(root);
        try (var environment = new RuntimeEnvironment(root, "authn-failure-test").start()) {
            URI endpoint = URI.create(JsonSupport.MAPPER.readTree(root.resolve("environment.json").toFile())
                    .required("authorizationServerEndpoint").asText());
            var client = HttpClient.newBuilder().sslContext(TlsMaterial.clientContext(root)).build();
            String proofRef = "AUTHN-" + UUID.randomUUID();
            var proofFailure = send(client, endpoint, ClientAssertionFixtures.create("valid", endpoint, material), proofRef, "invalid-proof");
            assertEquals(401, proofFailure.statusCode());
            assertFalse(JsonSupport.MAPPER.readTree(proofFailure.body()).has("access_token"));
            assertDecision(root, proofRef, "sender_constraint", "deny");
            assertNoDecision(root, proofRef, "client_authentication", "deny");

            String unsignedRef = "AUTHN-" + UUID.randomUUID();
            var unsignedClaims = com.nimbusds.jwt.SignedJWT.parse(
                    ClientAssertionFixtures.create("valid", endpoint, material)).getJWTClaimsSet();
            var unsigned = new com.nimbusds.jwt.PlainJWT(unsignedClaims).serialize();
            var unsignedResponse = send(client, endpoint, unsigned, unsignedRef, null);
            assertEquals(401, unsignedResponse.statusCode());
            assertFalse(JsonSupport.MAPPER.readTree(unsignedResponse.body()).has("access_token"));
            assertDecision(root, unsignedRef, "client_authentication", "deny");
            var authnRows = Files.readAllLines(root.resolve("events/telemetry/authn-validation.jsonl"));
            var unsignedObservation = JsonSupport.MAPPER.readTree(authnRows.getLast());
            assertEquals(unsignedRef, unsignedObservation.path("requestRef").asText());
            assertEquals("algorithm", unsignedObservation.path("category").asText());

            String requestRef = "AUTHN-" + UUID.randomUUID();
            var invalidRequest = client.send(HttpRequest.newBuilder(endpoint).timeout(Duration.ofSeconds(5))
                    .header("Content-Type", "application/x-www-form-urlencoded")
                    .header("X-Experiment-Scenario", "E001-AUTHN-001").header("X-Experiment-Variant", requestRef)
                    .POST(HttpRequest.BodyPublishers.ofString("grant_type=client_credentials&scope=invalid"))
                    .build(), HttpResponse.BodyHandlers.ofString());
            assertEquals(400, invalidRequest.statusCode());
            assertFalse(JsonSupport.MAPPER.readTree(invalidRequest.body()).has("access_token"));
            assertDecision(root, requestRef, "request_validation", "deny");
            assertNoDecision(root, requestRef, "client_authentication", "deny");

            // A directory in place of the private registry forces a local I/O failure during authentication.
            Path registry = root.resolve("private/canaries.jsonl");
            byte[] registryBytes = Files.readAllBytes(registry);
            Files.delete(registry); Files.createDirectory(registry);
            String internalRef = "AUTHN-" + UUID.randomUUID();
            var internalFailure = send(client, endpoint, ClientAssertionFixtures.create("valid", endpoint, material), internalRef, null);
            assertEquals(500, internalFailure.statusCode());
            var internalBody = JsonSupport.MAPPER.readTree(internalFailure.body());
            assertFalse(internalBody.has("access_token"));
            assertFalse(internalBody.has("detail"));
            assertEquals("urn:skltp-next:experiment-001:error:internal", internalBody.path("type").asText());
            assertDecision(root, internalRef, "internal_error", "deny");
            assertNoDecision(root, internalRef, "client_authentication", "deny");
            Files.delete(registry); Files.write(registry, registryBytes);
            assertEquals(200, send(client, endpoint, ClientAssertionFixtures.create("valid", endpoint, material),
                    "AUTHN-" + UUID.randomUUID(), null).statusCode());
        }
    }
    private static void assertDecision(Path root, String ref, String category, String result) throws Exception {
        assertTrue(Files.readAllLines(root.resolve("events/telemetry/decisions.jsonl")).stream().map(line -> {
            try { return JsonSupport.MAPPER.readTree(line); } catch (Exception e) { throw new IllegalStateException(e); }
        }).anyMatch(row -> ref.equals(row.path("variantId").asText())
                && category.equals(row.path("category").asText()) && result.equals(row.path("result").asText())));
    }
    private static void assertNoDecision(Path root, String ref, String category, String result) throws Exception {
        assertFalse(Files.readAllLines(root.resolve("events/telemetry/decisions.jsonl")).stream().map(line -> {
            try { return JsonSupport.MAPPER.readTree(line); } catch (Exception e) { throw new IllegalStateException(e); }
        }).anyMatch(row -> ref.equals(row.path("variantId").asText())
                && category.equals(row.path("category").asText()) && result.equals(row.path("result").asText())));
    }
    private static HttpResponse<String> send(HttpClient client, URI endpoint, String assertion, String ref, String dpop) throws Exception {
        String body = "grant_type=client_credentials&scope=" + encode(ExperimentConfig.SCOPE_READ)
                + "&client_assertion_type=" + encode("urn:ietf:params:oauth:client-assertion-type:jwt-bearer")
                + "&client_assertion=" + encode(assertion);
        var builder = HttpRequest.newBuilder(endpoint).timeout(Duration.ofSeconds(5))
                .header("Content-Type", "application/x-www-form-urlencoded")
                .header("X-Experiment-Scenario", "E001-AUTHN-001").header("X-Experiment-Variant", ref)
                .header("X-Experiment-Authn-Observation", "extended")
                .POST(HttpRequest.BodyPublishers.ofString(body));
        if (dpop != null) builder.header("DPoP", dpop);
        return client.send(builder.build(), HttpResponse.BodyHandlers.ofString());
    }
    private static String encode(String value) { return URLEncoder.encode(value, StandardCharsets.UTF_8); }
}
