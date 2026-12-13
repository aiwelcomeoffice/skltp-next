package se.skltpnext.experiment001.scenario;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;
import se.skltpnext.experiment001.ExperimentConfig;
import se.skltpnext.experiment001.authorization.CryptoMaterial;
import se.skltpnext.experiment001.authorization.TlsMaterial;
import se.skltpnext.experiment001.cli.RuntimeEnvironment;
import se.skltpnext.experiment001.consumer.Consumer;
import se.skltpnext.experiment001.evidence.ExtendedReadEvidence;
import se.skltpnext.experiment001.evidence.JsonSupport;
import se.skltpnext.experiment001.evidence.TraceBoundaryOracle;
import se.skltpnext.experiment001.metadata.MetadataStores;

import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static se.skltpnext.experiment001.evidence.TraceBoundaryOracle.SCENARIO;

class TraceBoundaryIntegrationTest {
    @TempDir Path temp;

    @Test @Timeout(90)
    void verifiesBoundaryAndDetectsChangedEvidence() throws Exception {
        Path root = temp.resolve("runtime");
        String run = "trace-test";
        CryptoMaterial.generate(root);
        TlsMaterial.generate(root);
        Files.createFile(root.resolve("console.log"));
        JsonSupport.writeJson(root.resolve("runtime-fixture.json"), Map.of("runId", run,
                "releaseVersion", "1.0.0", "parameterVersion", "1.0.0"));
        try (var _ = new RuntimeEnvironment(root, run).start()) {
            var runner = new ExtendedReadStimulus(root, run, SCENARIO);
            assertThrows(IllegalArgumentException.class, () -> runner.runVariant("unknown"));
            TraceBoundaryOracle.VARIANTS.forEach(runner::runVariant);
            var evidence = ExtendedReadEvidence.trace(root, run);
            Path file = temp.resolve("report.json");
            evidence.capture(file);
            var report = evidence.validate(file);
            assertNotNull(report);
            assertEquals("pass", report.status(), () -> report.variants().toString());
            assertEquals(4, report.variants().size());
            report.variants().forEach((id, result) -> {
                assertEquals(id.equals("disallowed-tracestate") ? "sanitized" : "restarted", result.action());
                assertEquals(200, result.httpStatus());
                assertEquals("allow", result.authorizationResult());
                assertTrue(result.parentMatches() && result.propagationSafe() && result.recoveryPassed());
                assertEquals(3, result.dependencyMillis().size());
            });
            assertTrue(report.channels().values().stream().allMatch(c -> c.hits() == 0));
            String summary = Files.readString(file);
            Files.writeString(file, summary.replace("restarted", "sanitized"));
            assertNull(evidence.validate(file));
            Files.writeString(file, summary);

            var oracle = new TraceBoundaryOracle(root, run);
            String raw = Files.readString(evidence.observations());
            assertFalse(raw.contains("E001-TRACE-"));
            Files.writeString(evidence.observations(), raw.replace("\"parentOnly\":true", "\"parentOnly\":false"));
            assertEquals("fail", oracle.evaluate("disallowed-tracestate").status());
            assertNull(evidence.validate(file));
            Files.writeString(evidence.observations(), raw.replace("parentDigest", "missing"));
            assertEquals("inconclusive", oracle.evaluate("oversized").status());
            Files.writeString(evidence.observations(), raw);

            Path spans = root.resolve("events/telemetry/spans.jsonl");
            String original = Files.readString(spans);
            Files.writeString(spans, original.replace("\"parentSpanId\":\"0000000000000000\"",
                    "\"parentSpanId\":\"3333333333333333\""));
            assertEquals("fail", oracle.evaluate("malformed").status());
            assertFalse(oracle.evaluate("all-zero").parentMatches());
            Files.writeString(spans, original);
            assertEquals(report, evidence.validate(file));
            String marker = Files.readAllLines(root.resolve("private/canaries.jsonl")).stream()
                    .filter(line -> line.contains("E001-TRACE-A-")).findFirst().orElseThrow();
            Files.writeString(root.resolve("console.log"), JsonSupport.MAPPER.readTree(marker).required("value").asText());
            assertNull(evidence.validate(file));
            Files.writeString(root.resolve("console.log"), "");
            assertEquals(report, evidence.validate(file));
            verifyPolicyDenial(root, run);
        }
    }

    private static void verifyPolicyDenial(Path root, String run) throws Exception {
        var endpoint = RuntimeEnvironment.read(root).producerEndpoint().resolve("/__policy/deny");
        try (var control = HttpClient.newBuilder().sslContext(TlsMaterial.clientContext(root)).build()) {
            assertEquals(200, control.send(HttpRequest.newBuilder(endpoint).POST(HttpRequest.BodyPublishers.noBody())
                    .build(), HttpResponse.BodyHandlers.discarding()).statusCode());
        }
        var discovery = new MetadataStores(root).discover();
        var consumer = new Consumer(root, run, false, Consumer.ObservationStimulus.EXTERNAL_STATE);
        var token = consumer.obtainToken(SCENARIO, "deny", discovery, Consumer.TokenKind.DPOP, ExperimentConfig.SCOPE_READ);
        var response = consumer.callResource(SCENARIO, "deny", discovery, "DPoP", token.value(),
                CryptoMaterial.load(root).dpopKey(), "consumer-a");
        assertEquals(403, response.status());
        assertEquals("urn:skltp-next:experiment-001:error:local-policy-deny", response.problemType());
    }
}
