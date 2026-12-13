package se.skltpnext.experiment001.scenario;

import se.skltpnext.experiment001.ExperimentConfig;
import se.skltpnext.experiment001.authorization.CryptoMaterial;
import se.skltpnext.experiment001.consumer.Consumer;
import se.skltpnext.experiment001.evidence.CanaryRegistry;
import se.skltpnext.experiment001.evidence.CompletedTrace;
import se.skltpnext.experiment001.evidence.ObservationScanner;
import se.skltpnext.experiment001.metadata.MetadataStores;
import se.skltpnext.experiment001.release.ExperimentRelease;
import se.skltpnext.experiment001.release.ReleaseValidator;

import java.nio.file.Path;
import java.util.UUID;

import static se.skltpnext.experiment001.evidence.TraceSeparationOracle.SCENARIO;

public record TraceSeparationStimulus(Path root, String run, String source) {
    public void runVariant(String variant) {
        var release = ExperimentRelease.prepared(root, run);
        if (release != ExperimentRelease.CORE) throw new IllegalArgumentException("OBS requires release 1.0.0");
        new ReleaseValidator().validate(release);
        var prior = CompletedTrace.load(root, run, source);
        String id = switch (variant) {
            case "reused-known-trace-id" -> prior.traceId();
            case "forged-valid-trace-id" -> UUID.randomUUID().toString().replace("-", "");
            default -> throw new IllegalArgumentException("Unexpected trace variant");
        };
        var engine = new ScenarioEngine(root, run);
        engine.reset();
        var registry = new CanaryRegistry(root.resolve("private"));
        for (String type : ObservationScanner.CLASSES) registry.newValue(type);
        var discovery = new MetadataStores(root).discover();
        var consumer = Consumer.withExternalTrace(root, run, id);
        var token = consumer.obtainToken(SCENARIO, variant, discovery, Consumer.TokenKind.DPOP, ExperimentConfig.SCOPE_READ);
        var key = CryptoMaterial.load(root).dpopKey();
        try {
            // Same trace and token, a fresh proof and client span on each request. No reset in between.
            consumer.callResource(SCENARIO, variant, discovery, "DPoP", token.value(), key, "consumer-a");
            consumer.callResource(SCENARIO, variant + "-repeat", discovery, "DPoP", token.value(), key, "consumer-a");
            engine.denyLocalPolicy();
            consumer.callResource(SCENARIO, variant + "-deny", discovery, "DPoP", token.value(), key, "consumer-a");
        } finally {
            engine.reset();
        }
    }
}
