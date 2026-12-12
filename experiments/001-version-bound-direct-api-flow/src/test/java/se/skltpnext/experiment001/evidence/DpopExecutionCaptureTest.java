package se.skltpnext.experiment001.evidence;

import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;
import se.skltpnext.experiment001.authorization.CryptoMaterial;
import se.skltpnext.experiment001.authorization.TlsMaterial;
import se.skltpnext.experiment001.cli.RuntimeEnvironment;
import java.nio.file.Files;
import java.nio.file.Path;
import static org.junit.jupiter.api.Assertions.*;

class DpopExecutionCaptureTest {
    @TempDir Path temp;
    @Test @Timeout(240)
    void capturesAndRevalidatesAllVariantsAndRejectsTampering() throws Exception {
        Path root = temp.resolve("runtime");
        CryptoMaterial.generate(root); TlsMaterial.generate(root);
        Files.writeString(root.resolve("console.log"), "");
        try (var env = new RuntimeEnvironment(root, "dpop-capture-test").start()) {
            var capture = new DpopExecutionCapture(root, "dpop-capture-test");
            for (String variant : DpopOracle.variants().stream().sorted().toList()) {
                Path destination = temp.resolve("evidence").resolve(variant);
                assertEquals("pass", capture.capture(variant, destination), variant);
                assertEquals("pass", capture.validate(destination, variant), variant);
                JsonSupport.validateResource("experiment-001/schemas/dpop-capture.schema.json",
                        JsonSupport.MAPPER.readTree(destination.resolve("capture.json").toFile()), "capture");
                var manifest = JsonSupport.MAPPER.readTree(destination.resolve("capture.json").toFile());
                Path privateFixture = root.resolve("private/dpop-capture")
                        .resolve(manifest.required("privateCapture").asText()).resolve("fixture");
                byte[] savedFixture = Files.readAllBytes(privateFixture);
                Files.writeString(privateFixture, "{}");
                assertEquals("inconclusive", capture.validate(destination, variant));
                Files.write(privateFixture, savedFixture);
                if (variant.endsWith("replayed-jti")) {
                    Path replay = privateFixture.resolveSibling("replay.json");
                    Path captureManifest = destination.resolve("capture.json");
                    byte[] savedReplay = Files.readAllBytes(replay);
                    byte[] savedManifest = Files.readAllBytes(captureManifest);
                    var attempts = JsonSupport.MAPPER.readTree(savedReplay);
                    ((ObjectNode) attempts.get(1)).put("proof", "different-synthetic-value");
                    Files.write(replay, JsonSupport.MAPPER.writeValueAsBytes(attempts));
                    ((ObjectNode) manifest).put("privateReplaySha256", JsonSupport.sha256(replay));
                    JsonSupport.writeJson(captureManifest, manifest);
                    assertEquals("inconclusive", capture.validate(destination, variant));
                    Files.write(replay, savedReplay);
                    Files.write(captureManifest, savedManifest);
                }
                assertEquals(22, manifest.path("channels").size());
                for (var channel : manifest.path("channels")) {
                    assertTrue(channel.path("exported").asBoolean(), variant);
                    assertEquals(0, channel.path("hitCount").asInt(), variant);
                }
                Path file = destination.resolve("events/telemetry/decisions.jsonl");
                byte[] original = Files.readAllBytes(file);
                Files.writeString(file, "altered");
                assertEquals("inconclusive", capture.validate(destination, variant));
                Files.write(file, original);
                Path extra = destination.resolve("extra"); Files.writeString(extra, "x");
                assertEquals("inconclusive", capture.validate(destination, variant)); Files.delete(extra);
                assertEquals("pass", capture.validate(destination, variant));
            }
        }
    }
}
