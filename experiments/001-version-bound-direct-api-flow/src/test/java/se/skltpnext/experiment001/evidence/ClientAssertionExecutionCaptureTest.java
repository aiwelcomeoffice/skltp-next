package se.skltpnext.experiment001.evidence;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;
import se.skltpnext.experiment001.authorization.CryptoMaterial;
import se.skltpnext.experiment001.authorization.TlsMaterial;
import se.skltpnext.experiment001.cli.RuntimeEnvironment;
import java.nio.file.Files;
import java.nio.file.Path;
import static org.junit.jupiter.api.Assertions.*;

class ClientAssertionExecutionCaptureTest {
    @TempDir Path temp;
    @Test @Timeout(120)
    void capturesAndScansAllDeclaredChannels() throws Exception {
        Path root = temp.resolve("runtime");
        CryptoMaterial.generate(root); TlsMaterial.generate(root);
        Files.writeString(root.resolve("console.log"), "");
        try (var environment = new RuntimeEnvironment(root, "capture-test").start()) {
            Path result = temp.resolve("evidence/wrong-sub");
            assertEquals("pass", new ClientAssertionExecutionCapture(root, "capture-test").capture("wrong-sub", result));
            var manifest = JsonSupport.MAPPER.readTree(result.resolve("capture.json").toFile());
            assertEquals("pass", manifest.path("status").asText());
            var capture = new ClientAssertionExecutionCapture(root, "capture-test");
            assertEquals("pass", capture.validate(result, "wrong-sub"));
            assertEquals("inconclusive", capture.validate(result, "wrong-iss"));
            Path decisions = result.resolve("events/telemetry/decisions.jsonl");
            byte[] original = Files.readAllBytes(decisions);
            Files.writeString(decisions, "tampered");
            assertEquals("inconclusive", capture.validate(result, "wrong-sub"));
            Files.write(decisions, original);
            Path response = result.resolve("http/negative.txt");
            byte[] responseBytes = Files.readAllBytes(response);
            Files.delete(response);
            assertEquals("inconclusive", capture.validate(result, "wrong-sub"));
            Files.write(response, responseBytes);
            assertEquals("pass", capture.validate(result, "wrong-sub"));
            Path unexpected = result.resolve("unexpected.txt");
            Files.writeString(unexpected, "unexpected content");
            assertEquals("inconclusive", capture.validate(result, "wrong-sub"));
            Files.delete(unexpected);
            assertEquals(22, manifest.path("channels").size());
            for (var channel : manifest.path("channels")) {
                assertTrue(channel.path("exported").asBoolean());
                assertEquals(0, channel.path("hitCount").asInt());
                Path file = result.resolve(channel.path("channel").asText());
                assertEquals(channel.path("sha256").asText(), JsonSupport.sha256(file));
            }
            assertThrows(IllegalStateException.class,
                    () -> new ClientAssertionExecutionCapture(root, "capture-test").capture("wrong-sub", result));
        }
    }
}
