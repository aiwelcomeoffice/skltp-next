package se.skltpnext.experiment002;

import com.fasterxml.jackson.databind.node.ObjectNode;
import com.nimbusds.jose.jwk.ECKey;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;
import se.skltpnext.experiment001.ExperimentConfig;
import se.skltpnext.experiment001.authorization.AccessTokenValidator;
import se.skltpnext.experiment001.authorization.CryptoMaterial;
import se.skltpnext.experiment001.authorization.TlsMaterial;
import se.skltpnext.experiment001.consumer.Consumer;
import se.skltpnext.experiment001.evidence.CanaryRegistry;
import se.skltpnext.experiment001.fixtures.SignedJwtFaults;
import se.skltpnext.experiment001.metadata.MetadataStores;
import se.skltpnext.experiment001.metadata.MetadataStores.DiscoveryResult;
import se.skltpnext.experiment001.metadata.MutableExperimentClock;
import se.skltpnext.experiment001.release.ReleaseValidator;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class AsOutageTest {
    static final String POLICY = "E002-AS-001";
    static final String REVOCATION = "E002-AS-002";
    static final String IAM_CACHE = "E002-AS-003";
    static final String COMPARISON = "E002-AS-004";
    private final Map<String, String> challenges = new LinkedHashMap<>();
    private final String run = "outage-" + UUID.randomUUID();
    @TempDir Path temp;

    @Test @Timeout(60)
    void producerDecidesWhileIssuerIsStopped() throws Exception {
        runOutage(POLICY);
    }

    @Test @Timeout(60)
    void revokedKeyWhileIssuerIsStopped() throws Exception {
        runOutage(REVOCATION);
    }

    @Test @Timeout(60)
    void iamCacheWhileIssuerIsStopped() throws Exception {
        runOutage(IAM_CACHE);
    }

    @Test @Timeout(60)
    void compareDpopErrorsWhileIssuerIsStopped() throws Exception {
        runOutage(COMPARISON);
    }

    private void runOutage(String scenario) throws Exception {
        ExperimentConfig.requireNoRetryConfiguration();
        new ReleaseValidator().validate();
        Path fixture = temp.resolve("fixture");
        Path client = temp.resolve("client");
        Path issuer = temp.resolve("issuer");
        Path producer = temp.resolve("producer");
        Path recovery = temp.resolve("recovery");
        var keys = CryptoMaterial.generate(fixture);
        TlsMaterial.generate(fixture);

        boolean cacheBoundary = IAM_CACHE.equals(scenario) || COMPARISON.equals(scenario);
        try (var as = new OutageListener(issuer, "as", run, 0);
             var api = new OutageListener(producer, "producer", run, 0)) {
            URI tokenEndpoint = as.endpoint().resolve("/token");
            URI readEndpoint = api.endpoint();
            assertNotEquals(as.pid(), api.pid());
            MetadataStores.writeBaseline(fixture, tokenEndpoint, readEndpoint, keys);
            provision(fixture, client, "client", keys);
            provision(fixture, issuer, "as", keys);
            provision(fixture, producer, "producer", keys);
            var discovery = new MetadataStores(client).discover();
            assertEquals(tokenEndpoint, discovery.tokenEndpoint());
            assertEquals(readEndpoint, discovery.producerEndpoint());
            start(as, client, tokenEndpoint);
            start(api, client, readEndpoint);

            var consumer = new Consumer(client, run, true);
            String original = obtain(scenario, consumer, discovery, "issue");
            var validator = new AccessTokenValidator(discovery.issuer(), discovery.authorizationServerSigningPublicKey());
            Instant expires = validator.validate(original).claims().getExpirationTime().toInstant();
            if (cacheBoundary) new MutableExperimentClock(producer).advance(Duration.ofSeconds(5));
            read(scenario, consumer, discovery, original, keys.dpopKey(), "before", 200);

            as.stop();
            assertFalse(as.alive());
            assertTrue(api.alive());
            var failure = assertThrows(Consumer.DependencyFailure.class,
                    () -> obtain(scenario, new Consumer(client, run, true), discovery, "offline-issue"));
            assertEquals("authorization-server", failure.dependency());
            assertEquals("transport-error", failure.reason());
            read(scenario, consumer, discovery, original, keys.dpopKey(), "offline-read", 200);
            if (!POLICY.equals(scenario)) {
                if (cacheBoundary) {
                    checkIamBoundary(scenario, fixture, producer, consumer, discovery, original, keys.dpopKey());
                }
                if (REVOCATION.equals(scenario) || COMPARISON.equals(scenario)) {
                    // Sign at the producer's logical time, including the last millisecond of the cache test.
                    new MutableExperimentClock(fixture).reset(new MutableExperimentClock(producer).instant());
                    revokeSigningKey(fixture, producer);
                    read(scenario, consumer, discovery, original, keys.dpopKey(), "offline-revoked", 401);
                }
                assertFalse(as.alive());
                assertTrue(api.alive());
                // Use the original public key independently of the producer's new trust state.
                validator.validate(original);
                assertTrue(Instant.now().isBefore(expires), "Inconclusive: token expired during outage");
            } else {
                api.command('d');
                read(scenario, consumer, discovery, original, keys.dpopKey(), "offline-deny", 403);
                assertTrue(Instant.now().isBefore(expires), "Inconclusive: token expired during outage");
                assertTrue(api.alive());

                try (var restarted = new OutageListener(recovery, "as", run, tokenEndpoint.getPort())) {
                    assertEquals(tokenEndpoint, restarted.endpoint().resolve("/token"));
                    provision(fixture, recovery, "as", keys);
                    start(restarted, client, tokenEndpoint);
                    api.command('a');
                    var fresh = new Consumer(client, run, true);
                    String renewed = obtain(scenario, fresh, discovery, "reissue");
                    assertFalse(original.equals(renewed), "Expected a new token");
                    read(scenario, fresh, discovery, renewed, keys.dpopKey(), "recovered", 200);
                    restarted.stop();
                }
            }
            api.stop();
        }
        new OutageEvidence(temp, run, scenario).verify(challenges);
    }

    private void checkIamBoundary(String scenario, Path fixture, Path producer, Consumer consumer,
                                  DiscoveryResult discovery, String token, ECKey key) throws Exception {
        var clock = new MutableExperimentClock(producer);
        new MetadataStores(producer).sourceAvailable("iam", false);
        Files.move(producer.resolve("metadata/iam-rev-1.jws.json"), temp.resolve("withdrawn-iam.jws.json"));
        clock.advance(Duration.ofSeconds(25));
        // Membership has the same maximum age. Renew it independently at the IAM boundary.
        new MutableExperimentClock(fixture).advance(Duration.ofSeconds(30));
        publish(fixture, producer, "membership", new MetadataStores(fixture).nextRevision("membership"));
        read(scenario, consumer, discovery, token, key, "iam-limit", 200);
        if (COMPARISON.equals(scenario)) {
            String invalid = SignedJwtFaults.badSignature(token);
            new CanaryRegistry(fixture.resolve("private")).register("access_token", invalid);
            var validator = new AccessTokenValidator(discovery.issuer(), discovery.authorizationServerSigningPublicKey());
            var failure = assertThrows(AccessTokenValidator.TokenValidationException.class, () -> validator.validate(invalid));
            assertEquals("bad-signature", failure.safeReason());
            read(scenario, consumer, discovery, invalid, key, "bad-signature", 401);
        }
        clock.advance(Duration.ofMillis(1));
        read(scenario, consumer, discovery, token, key, "iam-stale", 401);
        var control = new MetadataStores(producer, "control", null);
        assertTrue(control.bothMembershipsActive());
        control.readAndValidate("service");
    }

    private static void revokeSigningKey(Path fixture, Path producer) throws Exception {
        var publisher = new MetadataStores(fixture);
        var revision = publisher.nextRevision("iam");
        assertEquals("active", revision.required("authorizationServerSigningKeyStatus").asText());
        revision.put("authorizationServerSigningKeyStatus", "revoked");
        publish(fixture, producer, "iam", revision);
        new MutableExperimentClock(producer).advance(Duration.ofMillis(1000));
    }

    private static void publish(Path fixture, Path producer, String family, ObjectNode revision) throws Exception {
        MetadataStores.writeSigned(fixture, family, revision, CryptoMaterial.metadataSigningKey(fixture, family));
        // The producer gets only the signed revision. Keep its process and cache intact.
        Path signed = Path.of("metadata/" + family + "-rev-2.jws.json");
        Files.copy(fixture.resolve(signed), producer.resolve(signed));
        new MetadataStores(producer).activate(family, 2);
    }

    private static String obtain(String scenario, Consumer consumer, DiscoveryResult discovery, String variant) {
        return consumer.obtainToken(scenario, variant, discovery, Consumer.TokenKind.DPOP, ExperimentConfig.SCOPE_READ).value();
    }

    private void read(String scenario, Consumer consumer, DiscoveryResult discovery,
                      String token, ECKey key, String variant, int expected) {
        var response = consumer.callResource(scenario, variant, discovery, "DPoP", token, key, "consumer-a");
        assertEquals(expected, response.status(), variant);
        assertTrue(response.contractValidated(), variant);
        if (expected == 401) {
            assertEquals("urn:skltp-next:experiment-001:error:invalid-token", response.problemType());
            challenges.put(variant, switch (response.wwwAuthenticate()) {
                case "Bearer realm=\"experiment-001\", error=\"invalid_token\"" -> "bearer-invalid-token";
                case "DPoP error=\"invalid_token\", algs=\"ES256\"" -> "dpop-invalid-token";
                default -> fail("Unexpected challenge on 401");
            });
            if (REVOCATION.equals(scenario))
                assertEquals("DPoP error=\"invalid_token\", algs=\"ES256\"", response.wwwAuthenticate());
        }
        if (expected == 403)
            assertEquals("urn:skltp-next:experiment-001:error:local-policy-deny", response.problemType());
    }

    private static void start(OutageListener listener, Path client, URI uri) throws Exception {
        listener.command('s');
        try (var http = HttpClient.newBuilder().sslContext(TlsMaterial.clientContext(client)).build()) {
            var ready = HttpRequest.newBuilder(uri.resolve("/ready")).timeout(Duration.ofSeconds(2)).GET().build();
            assertEquals(204, http.send(ready, HttpResponse.BodyHandlers.discarding()).statusCode());
        }
    }

    private static void provision(Path fixture, Path root, String role, CryptoMaterial keys) throws Exception {
        for (String folder : List.of("metadata", "public-trust")) {
            Files.createDirectories(root.resolve(folder));
            try (var paths = Files.list(fixture.resolve(folder))) {
                for (Path file : paths.filter(Files::isRegularFile).toList())
                    Files.copy(file, root.resolve(folder).resolve(file.getFileName()));
            }
        }
        Path dir = Files.createDirectory(root.resolve("private"));
        String store = role.equals("client") ? "truststore" : role;
        for (String name : List.of(store + ".p12", "tls-passwords.json"))
            Files.copy(fixture.resolve("private").resolve(name), dir.resolve(name));
        if (role.equals("producer")) return;

        // The existing fixture loader reads four JWKs. Supply only public halves for unused roles.
        for (var entry : java.util.Map.of("metadata", keys.metadataKey(),
                "client-authentication", keys.clientAuthenticationKey(), "dpop", keys.dpopKey(),
                "authorization-server-signing", keys.authorizationServerSigningKey()).entrySet()) {
            boolean owns = role.equals("client") ? List.of("client-authentication", "dpop").contains(entry.getKey())
                    : entry.getKey().equals("authorization-server-signing");
            ECKey key = owns ? entry.getValue() : entry.getValue().toPublicJWK();
            Files.writeString(dir.resolve(entry.getKey() + ".jwk.json"), key.toJSONString());
        }
    }
}
