package se.skltpnext.experiment001.scenario;

import se.skltpnext.experiment001.ExperimentConfig;
import se.skltpnext.experiment001.release.ExperimentRelease;
import se.skltpnext.experiment001.authorization.CryptoMaterial;
import se.skltpnext.experiment001.consumer.Consumer;
import se.skltpnext.experiment001.evidence.CanaryRegistry;
import se.skltpnext.experiment001.evidence.JsonSupport;
import se.skltpnext.experiment001.evidence.MediaTypeOracle;
import se.skltpnext.experiment001.evidence.TraceBoundaryOracle;
import se.skltpnext.experiment001.evidence.ObservationScanner;
import se.skltpnext.experiment001.metadata.MetadataStores;
import se.skltpnext.experiment001.release.ReleaseValidator;

import java.nio.file.Path;
import java.util.Map;

public record ExtendedReadStimulus(Path root, String run, String scenario) {
    public void runVariant(String variant) {
        var release = ExperimentRelease.prepared(root, run);
        var stimulus = switch (scenario + "/" + variant) {
            case "E001-CON-003/wrong-content-type" -> Consumer.ObservationStimulus.WRONG_CONTENT_TYPE;
            case "E001-CON-003/unacceptable-accept" -> Consumer.ObservationStimulus.UNACCEPTABLE_ACCEPT;
            case "E001-OBS-003/malformed" -> Consumer.ObservationStimulus.MALFORMED_PARENT;
            case "E001-OBS-003/all-zero" -> Consumer.ObservationStimulus.ZERO_TRACE_ID;
            case "E001-OBS-003/oversized" -> Consumer.ObservationStimulus.OVERSIZED_PARENT;
            case "E001-OBS-003/disallowed-tracestate" -> Consumer.ObservationStimulus.EXTERNAL_STATE;
            default -> throw new IllegalArgumentException("Unknown extended read variant");
        };
        if (release != ExperimentRelease.CORE && !MediaTypeOracle.SCENARIO.equals(scenario))
            throw new IllegalArgumentException("Trace variants require release 1.0.0");
        new ReleaseValidator().validate(release);
        var engine = new ScenarioEngine(root, run);
        engine.reset();
        var registry = new CanaryRegistry(root.resolve("private"));
        for (String type : ObservationScanner.CLASSES) registry.newValue(type);
        var discovery = new MetadataStores(root).discover();
        var consumer = new Consumer(root, run, false, stimulus);
        var token = consumer.obtainToken(scenario, variant, discovery, Consumer.TokenKind.DPOP, ExperimentConfig.SCOPE_READ);
        var key = CryptoMaterial.load(root).dpopKey();
        try {
            observe(variant, consumer.callResource(scenario, variant, discovery, "DPoP", token.value(), key, "consumer-a"));
        } finally {
            // Same token and endpoint, fresh proof, no reset before the clean control.
            String recovery = variant + "-recovery";
            observe(recovery, new Consumer(root, run).callResource(scenario, recovery, discovery,
                    "DPoP", token.value(), key, "consumer-a"));
        }
        engine.reset();
    }

    private void observe(String variant, Consumer.ResourceResponse response) {
        if (TraceBoundaryOracle.SCENARIO.equals(scenario)) {
            JsonSupport.appendJsonLine(root.resolve("private/trace.jsonl"), Map.of(
                    "runId", run, "scenarioId", scenario, "variantId", variant,
                    "component", "consumer", "httpStatus", response.status(),
                    "contractPassed", response.contractValidated(), "spanId", response.consumerSpanId()));
        }
    }
}
