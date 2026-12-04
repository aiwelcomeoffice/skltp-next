package se.skltpnext.experiment001.authorization;

import com.nimbusds.jwt.SignedJWT;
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
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

class ClientAssertionReplayBoundaryHttpsTest {
    @TempDir Path temp;
    @Test @Timeout(120)
    void replayRemainsRejectedThroughExpiryPlusTolerance() throws Exception {
        Path root = temp.resolve("runtime");
        var material = CryptoMaterial.generate(root); TlsMaterial.generate(root);
        var clock = new MutableClock(Instant.now());
        try (var environment = new RuntimeEnvironment(root, "authn-boundary-test", clock).start()) {
            URI endpoint = URI.create(JsonSupport.MAPPER.readTree(root.resolve("environment.json").toFile())
                    .required("authorizationServerEndpoint").asText());
            var client = HttpClient.newBuilder().sslContext(TlsMaterial.clientContext(root)).build();
            clock.now = Instant.now();
            String assertion = ClientAssertionFixtures.create("replayed-jti", endpoint, material);
            Instant expiry = SignedJWT.parse(assertion).getJWTClaimsSet().getExpirationTime().toInstant();
            var initial = send(client, endpoint, assertion);
            assertEquals(200, initial.statusCode());
            assertTrue(JsonSupport.MAPPER.readTree(initial.body()).has("access_token"));
            clock.now = expiry.plusSeconds(1);
            assertDenied(send(client, endpoint, assertion));
            assertEquals("replay", lastCategory(root));
            clock.now = expiry.plusSeconds(2);
            assertDenied(send(client, endpoint, assertion));
            assertEquals("replay", lastCategory(root));
            clock.now = expiry.plusSeconds(2).plusNanos(1);
            assertDenied(send(client, endpoint, assertion));
            assertEquals("time", lastCategory(root));
            clock.now = Instant.now();
            assertEquals(200, send(client, endpoint, ClientAssertionFixtures.create("valid", endpoint, material)).statusCode());
        }
    }
    private static void assertDenied(HttpResponse<String> response) throws Exception {
        assertEquals(401, response.statusCode());
        assertFalse(JsonSupport.MAPPER.readTree(response.body()).has("access_token"));
    }
    private static String lastCategory(Path root) throws Exception {
        String row = Files.readAllLines(root.resolve("events/telemetry/authn-validation.jsonl")).getLast();
        return JsonSupport.MAPPER.readTree(row).required("category").asText();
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
    private static final class MutableClock extends Clock {
        private volatile Instant now;
        private MutableClock(Instant now) { this.now = now; }
        @Override public ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(ZoneId zone) { return Clock.fixed(now, zone); }
        @Override public Instant instant() { return now; }
    }
}
