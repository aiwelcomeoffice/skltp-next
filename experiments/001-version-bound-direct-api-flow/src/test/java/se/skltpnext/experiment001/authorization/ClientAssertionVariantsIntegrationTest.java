package se.skltpnext.experiment001.authorization;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;
import se.skltpnext.experiment001.ExperimentConfig;
import se.skltpnext.experiment001.cli.RuntimeEnvironment;
import se.skltpnext.experiment001.evidence.JsonSupport;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.nio.file.Files;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** External token-endpoint checks; no variant identifier is sent to the server. */
class ClientAssertionVariantsIntegrationTest {
    @TempDir Path temp;

    @Test
    @Timeout(120)
    void nineIsolatedVariantsAndRecovery() throws Exception {
        Path runtime = temp.resolve("runtime");
        var material = CryptoMaterial.generate(runtime);
        TlsMaterial.generate(runtime);
        try (var environment = new RuntimeEnvironment(runtime, "authn-variants-test").start()) {
            URI endpoint = URI.create(JsonSupport.MAPPER.readTree(runtime.resolve("environment.json").toFile())
                    .required("authorizationServerEndpoint").asText());
            HttpClient client = HttpClient.newBuilder().sslContext(TlsMaterial.clientContext(runtime)).build();
            Map<String, String> expectedCategories = Map.of(
                    "replayed-jti", "replay", "wrong-iss", "relation", "wrong-sub", "relation",
                    "wrong-audience", "relation", "expired", "time", "not-yet-valid", "time",
                    "bad-signature", "signature", "disallowed-algorithm", "algorithm", "missing-jti", "required-claim");
            Path observations = runtime.resolve("events/telemetry/authn-validation.jsonl");
            for (String variant : List.of("replayed-jti", "wrong-iss", "wrong-sub", "wrong-audience",
                    "expired", "not-yet-valid", "bad-signature", "disallowed-algorithm", "missing-jti")) {
                String assertion = assertion(variant, endpoint, material);
                if (variant.equals("replayed-jti"))
                    assertEquals(200, send(client, endpoint, assertion).statusCode(), "initial replay use");
                HttpResponse<String> denied = send(client, endpoint, assertion);
                assertEquals(401, denied.statusCode(), variant);
                assertFalse(JsonSupport.MAPPER.readTree(denied.body()).has("access_token"), variant);
                String observation = Files.readAllLines(observations).getLast();
                var recorded = JsonSupport.MAPPER.readTree(observation);
                assertEquals(expectedCategories.get(variant), recorded.required("category").asText(), variant);
                assertEquals(4, recorded.size(), "only approved fields may be observed");
                assertFalse(observation.contains(assertion), "assertion must not enter observation");
                assertEquals(200, send(client, endpoint, assertion("valid", endpoint, material)).statusCode(),
                        "positive recovery after " + variant);
            }
            // A rejected assertion must not consume the identifier of a later valid one.
            for (String invalid : List.of("not-yet-valid", "bad-signature")) {
                String jti = "E001-ASSERTION-" + UUID.randomUUID();
                assertEquals(401, send(client, endpoint, assertion(invalid, endpoint, material, jti)).statusCode(), invalid);
                assertEquals(200, send(client, endpoint, assertion("valid", endpoint, material, jti)).statusCode(),
                        "rejected assertion must not consume jti: " + invalid);
            }
        }
    }

    private static String assertion(String variant, URI endpoint, CryptoMaterial material) throws Exception {
        return se.skltpnext.experiment001.fixtures.ClientAssertionFixtures.create(variant, endpoint, material);
    }

    private static String assertion(String variant, URI endpoint, CryptoMaterial material, String jti) throws Exception {
        return se.skltpnext.experiment001.fixtures.ClientAssertionFixtures.create(variant, endpoint, material, jti);
    }

    private static HttpResponse<String> send(HttpClient client, URI endpoint, String assertion) throws Exception {
        String body = "grant_type=client_credentials&scope=" + encode(ExperimentConfig.SCOPE_READ)
                + "&client_assertion_type=" + encode("urn:ietf:params:oauth:client-assertion-type:jwt-bearer")
                + "&client_assertion=" + encode(assertion);
        return client.send(HttpRequest.newBuilder(endpoint).timeout(Duration.ofSeconds(5))
                .header("Content-Type", "application/x-www-form-urlencoded")
                .header("X-Experiment-Scenario", "E001-AUTHN-001")
                .header("X-Experiment-Variant", "AUTHN-" + UUID.randomUUID())
                .header("X-Experiment-Authn-Observation", "extended")
                .POST(HttpRequest.BodyPublishers.ofString(body)).build(), HttpResponse.BodyHandlers.ofString());
    }

    private static String encode(String value) { return URLEncoder.encode(value, StandardCharsets.UTF_8); }
}
