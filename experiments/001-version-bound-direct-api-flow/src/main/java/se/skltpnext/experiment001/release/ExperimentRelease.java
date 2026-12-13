package se.skltpnext.experiment001.release;

import se.skltpnext.experiment001.evidence.JsonSupport;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/** Both local releases use the same version for the release and its read contract. */
public enum ExperimentRelease {
    CORE("1.0.0"), MEDIA("1.0.1");

    private final String version;

    ExperimentRelease(String version) { this.version = version; }

    public String version() { return version; }
    public String index() { return "experiment-001/release/index-" + version + ".json"; }
    public String contract() { return "experiment-001/contracts/read-api-" + version + ".openapi.json"; }

    public static ExperimentRelease select(String version) {
        for (var release : values()) if (release.version.equals(version)) return release;
        throw new IllegalArgumentException("Unsupported experiment release");
    }

    public static ExperimentRelease forRuntime(Path root) {
        Path fixture = root.resolve("runtime-fixture.json");
        // In-process core tests construct the environment directly, without CLI fixture preparation.
        if (Files.notExists(fixture)) return CORE;
        return prepared(root, null);
    }

    public static ExperimentRelease prepared(Path root, String runId) {
        try {
            var node = JsonSupport.MAPPER.readTree(root.resolve("runtime-fixture.json").toFile());
            if (runId != null && !runId.equals(node.required("runId").textValue()))
                throw new IllegalArgumentException("Unexpected prepared run");
            if (!"1.0.0".equals(node.required("parameterVersion").textValue()))
                throw new IllegalArgumentException("Unsupported parameters");
            return select(node.required("releaseVersion").textValue());
        } catch (IOException e) {
            throw new IllegalStateException("Cannot read prepared release", e);
        }
    }
}
