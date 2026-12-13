package se.skltpnext.experiment001.scenario;

import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import se.skltpnext.experiment001.authorization.CryptoMaterial;
import se.skltpnext.experiment001.authorization.TlsMaterial;
import se.skltpnext.experiment001.cli.RuntimeEnvironment;
import se.skltpnext.experiment001.evidence.CanaryRegistry;
import se.skltpnext.experiment001.evidence.JsonSupport;
import se.skltpnext.experiment001.evidence.ExtendedReadEvidence;
import se.skltpnext.experiment001.evidence.MediaTypeOracle;
import se.skltpnext.experiment001.metadata.MetadataStores;
import se.skltpnext.experiment001.release.ExperimentRelease;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class MediaTypeIntegrationTest {
    @TempDir Path temp;

    @ParameterizedTest @EnumSource(ExperimentRelease.class) @Timeout(90)
    void observesBothRejectionsAndRecovers(ExperimentRelease release) throws Exception {
        Path root = temp.resolve("runtime");
        String run = "media-test";
        CryptoMaterial.generate(root);
        TlsMaterial.generate(root);
        Files.createFile(root.resolve("console.log"));
        Path fixture = root.resolve("runtime-fixture.json");
        JsonSupport.writeJson(fixture, java.util.Map.of("runId", run, "releaseVersion", release.version(),
                "parameterVersion", "1.0.0"));
        boolean fixed = release == ExperimentRelease.MEDIA;
        try (var _ = new RuntimeEnvironment(root, run).start()) {
            var runner = new ExtendedReadStimulus(root, run, MediaTypeOracle.SCENARIO);
            assertThrows(IllegalArgumentException.class, () -> runner.runVariant("unknown"));
            runner.runVariant("wrong-content-type");
            runner.runVariant("unacceptable-accept");
            var evidence = ExtendedReadEvidence.media(root, run);
            Path file = temp.resolve("report.json");
            evidence.capture(file);
            var report = evidence.validate(file);
            assertNotNull(report);
            assertEquals(release.version(), report.releaseVersion());
            assertEquals(release.version(), report.contractVersion());
            assertEquals(JsonSupport.sha256(JsonSupport.readResourceBytes(release.contract())), report.contractSha256());
            assertEquals(fixed ? "pass" : "fail", report.status());
            assertEquals("kappa-2.1.1", report.validator());
            var wrongType = report.variants().get("wrong-content-type");
            assertEquals(fixed ? "pass" : "fail", wrongType.status());
            assertEquals(415, wrongType.httpStatus());
            assertEquals(fixed, wrongType.documented());
            assertEquals(fixed, wrongType.providerPassed());
            assertEquals(fixed, wrongType.consumerPassed());
            var accept = report.variants().get("unacceptable-accept");
            assertEquals("pass", accept.status());
            assertEquals(406, accept.httpStatus());
            assertTrue(accept.documented());
            assertTrue(accept.providerPassed());
            assertTrue(accept.consumerPassed());
            for (var result : report.variants().values()) {
                assertTrue(result.problemMatches());
                assertTrue(result.deniedBeforeRead());
                assertTrue(result.recoveryPassed());
                assertEquals(3, result.dependencyMillis().size());
            }
            assertTrue(report.channels().values().stream().allMatch(c -> c.hits() == 0));

            String original = Files.readString(file);
            String prepared = Files.readString(fixture);
            JsonSupport.writeJson(fixture, java.util.Map.of("runId", run, "releaseVersion", fixed ? "1.0.0" : "1.0.1",
                    "parameterVersion", "1.0.0"));
            assertNull(evidence.validate(file));
            assertThrows(MetadataStores.MetadataFailure.class, () -> new MetadataStores(root).discover());
            Files.writeString(fixture, prepared);
            Files.writeString(file, original.replace("pass", "fail"));
            assertNull(evidence.validate(file));
            Files.writeString(file, original);
            Path observations = root.resolve("private/media.jsonl");
            String http = Files.readString(observations);
            Files.writeString(observations, http.replace("406", "404"));
            var oracle = new MediaTypeOracle(root, run);
            assertEquals("fail", oracle.evaluate("unacceptable-accept").status());
            assertNull(evidence.validate(file));
            Files.writeString(observations, http.replace("text/plain", "application/json"));
            assertEquals("inconclusive", oracle.evaluate("unacceptable-accept").status());
            Files.writeString(observations, http);

            Path decisions = root.resolve("events/telemetry/decisions.jsonl");
            String originalDecisions = Files.readString(decisions);
            String read = originalDecisions.lines().filter(line -> line.contains("unacceptable-accept-recovery")
                    && line.contains("producer.business-operation")).findFirst().orElseThrow();
            Files.writeString(decisions, originalDecisions + read.replace("-recovery", "") + "\n");
            assertEquals("fail", oracle.evaluate("unacceptable-accept").status());
            Files.writeString(decisions, originalDecisions.replace(read, ""));
            assertFalse(oracle.evaluate("unacceptable-accept").recoveryPassed());
            assertEquals("fail", oracle.evaluate("unacceptable-accept").status());
            Files.writeString(decisions, originalDecisions);
            assertEquals(report, evidence.validate(file));
            Files.writeString(root.resolve("console.log"), new CanaryRegistry(root.resolve("private")).newValue("sensitive_claim"));
            assertNull(evidence.validate(file));
            Files.delete(root.resolve("events/contract/validations.jsonl"));
            assertNull(evidence.validate(file));
            assertEquals("inconclusive", oracle.evaluate("unacceptable-accept").status());
        }
    }
}
