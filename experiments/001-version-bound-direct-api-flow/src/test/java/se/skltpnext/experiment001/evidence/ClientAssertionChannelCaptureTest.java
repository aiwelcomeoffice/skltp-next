package se.skltpnext.experiment001.evidence;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import static org.junit.jupiter.api.Assertions.*;

class ClientAssertionChannelCaptureTest {
    @TempDir Path temp;

    @Test
    void scansFrozenBytesAndNeverExportsAHit() throws Exception {
        Path privateDir = temp.resolve("private");
        Files.createDirectories(privateDir);
        var canaries = new CanaryRegistry(privateDir);
        String secret = canaries.newValue("client_assertion");
        Path registry = privateDir.resolve("canaries.jsonl");
        Path insufficientStage = privateDir.resolve("stage/insufficient");
        Path insufficientExport = temp.resolve("evidence/insufficient");
        assertThrows(IllegalStateException.class, () -> ClientAssertionChannelCapture.capture(
                "data".getBytes(StandardCharsets.UTF_8), insufficientStage, registry, insufficientExport));
        assertFalse(Files.exists(insufficientStage));
        assertFalse(Files.exists(insufficientExport));
        for (String type : ObservationScanner.CLASSES)
            if (!type.equals("client_assertion")) canaries.newValue(type);
        byte[] clean = "{\"category\":\"signature\"}\n".getBytes(StandardCharsets.UTF_8);
        Path cleanExport = temp.resolve("evidence/clean.jsonl");
        var cleanResult = ClientAssertionChannelCapture.capture(clean, privateDir.resolve("stage/clean"), registry, cleanExport);
        assertTrue(cleanResult.exported());
        assertEquals(0, cleanResult.hitCount());
        assertArrayEquals(clean, Files.readAllBytes(cleanExport));
        assertEquals(JsonSupport.sha256(clean), cleanResult.sha256());

        byte[] leak = ("unexpected " + secret).getBytes(StandardCharsets.UTF_8);
        Path leakedExport = temp.resolve("evidence/leaked.txt");
        Path quarantined = privateDir.resolve("stage/leaked");
        var leakResult = ClientAssertionChannelCapture.capture(leak, quarantined, registry, leakedExport);
        assertFalse(leakResult.exported());
        assertTrue(leakResult.hitCount() > 0);
        assertFalse(Files.exists(leakedExport));
        assertArrayEquals(leak, Files.readAllBytes(quarantined));
        assertFalse(JsonSupport.MAPPER.writeValueAsString(leakResult).contains(secret));
        assertThrows(IllegalStateException.class, () -> ClientAssertionChannelCapture.capture(clean, quarantined, registry, leakedExport));
    }
}
