package se.skltpnext.experiment001.evidence;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.List;
import java.util.Map;

/** Freeze and scan private source bytes before any copy enters an evidence directory. */
public final class ClientAssertionChannelCapture {
    private ClientAssertionChannelCapture() { }

    public static Result capture(byte[] source, Path privateStage, Path registry, Path export) throws Exception {
        Path frozenRegistry = privateStage.resolveSibling(privateStage.getFileName() + ".registry");
        if (Files.exists(privateStage) || Files.exists(frozenRegistry) || Files.exists(export))
            throw new IllegalStateException("Capture destinations must be fresh");
        byte[] registrySnapshot = Files.readAllBytes(registry);
        requireCompleteRegistry(registrySnapshot);
        byte[] frozen = source.clone();
        Files.createDirectories(privateStage.getParent());
        Files.write(frozenRegistry, registrySnapshot, StandardOpenOption.CREATE_NEW);
        Files.write(privateStage, frozen, StandardOpenOption.CREATE_NEW);
        String digest = JsonSupport.sha256(frozen);
        var findings = ObservationScanner.scan(privateStage, frozenRegistry);
        if (!digest.equals(JsonSupport.sha256(privateStage)))
            throw new IllegalStateException("Private capture changed during scan");
        long hits = ObservationScanner.hits(findings);
        if (hits == 0) {
            Files.createDirectories(export.getParent());
            Files.write(export, frozen, StandardOpenOption.CREATE_NEW);
        }
        return new Result(digest, hits, hits == 0, findings);
    }

    static void requireCompleteRegistry(byte[] registry) throws Exception {
        var classes = new java.util.HashSet<String>();
        var ids = new java.util.HashSet<String>();
        for (String line : new String(registry, java.nio.charset.StandardCharsets.UTF_8).lines().toList()) {
            if (line.isBlank()) continue;
            var row = JsonSupport.MAPPER.readTree(line);
            String type = row.path("type").asText();
            String id = row.path("canaryId").asText();
            if (row.size() != 3 || !ObservationScanner.CLASSES.contains(type)
                    || !id.matches("CANARY-" + type.toUpperCase(java.util.Locale.ROOT).replace('_', '-')
                            + "-[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")
                    || !row.path("value").isTextual() || row.path("value").asText().isEmpty() || !ids.add(id))
                throw new IllegalStateException("Invalid private canary registry");
            classes.add(type);
        }
        if (!classes.containsAll(ObservationScanner.CLASSES))
            throw new IllegalStateException("Incomplete private canary registry");
    }

    public record Result(String sha256, long hitCount, boolean exported, List<Map<String, Object>> findings) { }
}
