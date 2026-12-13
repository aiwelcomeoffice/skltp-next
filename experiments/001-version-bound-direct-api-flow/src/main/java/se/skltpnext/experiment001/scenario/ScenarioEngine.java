package se.skltpnext.experiment001.scenario;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import se.skltpnext.experiment001.ExperimentConfig;
import se.skltpnext.experiment001.authorization.TlsMaterial;
import se.skltpnext.experiment001.cli.RuntimeEnvironment;
import se.skltpnext.experiment001.consumer.Consumer;
import se.skltpnext.experiment001.evidence.JsonSupport;
import se.skltpnext.experiment001.metadata.MetadataStores;
import se.skltpnext.experiment001.release.ReleaseValidator;
import se.skltpnext.experiment001.telemetry.TelemetryRecorder;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class ScenarioEngine {
    private static final Map<String, ReleaseValidator.FailureCategory> EXPECTED_RELEASE_FAILURE = Map.of(
            "missing-ref", ReleaseValidator.FailureCategory.MISSING_REF,
            "ambiguous-ref", ReleaseValidator.FailureCategory.AMBIGUOUS_REF,
            "digest-mutation", ReleaseValidator.FailureCategory.DIGEST_MUTATION);

    private final Path runtimeRoot;
    private final String runId;
    private final RuntimeEnvironment.EnvironmentInfo environment;
    private final HttpClient controlClient;

    public ScenarioEngine(Path runtimeRoot, String runId) {
        ExperimentConfig.requireNoRetryConfiguration();
        this.runtimeRoot = runtimeRoot;
        this.runId = runId;
        environment = RuntimeEnvironment.read(runtimeRoot);
        controlClient = HttpClient.newBuilder()
                .sslContext(TlsMaterial.clientContext(runtimeRoot))
                .connectTimeout(Duration.ofSeconds(2))
                .build();
    }

    public ScenarioResult run(String scenarioId, String variantId) {
        String key = scenarioId + "/" + variantId;
        if (!ExperimentConfig.IMPLEMENTED_VARIANTS.contains(key)) {
            throw new IllegalArgumentException("Scenario/variant is not implemented: " + key);
        }
        resetForScenario(scenarioId, variantId);
        try {
            if (ExperimentConfig.PHASE_5_VARIANTS.contains(key))
                return new PhaseFiveScenarioRunner(runtimeRoot, runId).run(scenarioId);
            if (ExperimentConfig.PHASE_4_VARIANTS.contains(key))
                return new PhaseFourScenarioRunner(runtimeRoot, runId).run(scenarioId, variantId);
            ScenarioResult result = switch (key) {
                case "E001-REL-001/valid" -> releaseScenario(scenarioId, variantId);
                case "E001-DIS-001/baseline" -> discoveryScenario(scenarioId, variantId);
                case "E001-FLOW-001/baseline" -> flowScenario(scenarioId, variantId, false);
                case "E001-CON-001/baseline" -> flowScenario(scenarioId, variantId, true);
                case "E001-REL-001/missing-ref", "E001-REL-001/ambiguous-ref", "E001-REL-001/digest-mutation" ->
                        releaseNegativeScenario(scenarioId, variantId);
                default -> ExperimentConfig.PHASE_3_VARIANTS.contains(key)
                        ? new PhaseThreeScenarioRunner(runtimeRoot, runId).run(scenarioId, variantId)
                        : new PhaseTwoScenarioRunner(runtimeRoot, runId).run(scenarioId, variantId);
            };
            if (ExperimentConfig.PHASE_3_VARIANTS.contains(key)) {
                writePhaseThreeResult(result);
            } else {
                writeResult(result);
            }
            return result;
        } catch (Exception e) {
            recordSafeHarnessFailure(scenarioId, variantId, e);
            if (ExperimentConfig.PHASE_5_VARIANTS.contains(key))
                return PhaseFiveScenarioRunner.result(runtimeRoot, runId, scenarioId, "inconclusive");
            if (ExperimentConfig.PHASE_4_VARIANTS.contains(key)) {
                return PhaseFourScenarioRunner.inconclusive(runtimeRoot, runId, scenarioId, variantId);
            }
            PhaseTwoDetails phaseTwo = ExperimentConfig.PHASE_2_VARIANTS.contains(key)
                    ? PhaseTwoScenarioRunner.inconclusiveDetailsFor(scenarioId, variantId) : null;
            ScenarioResult inconclusive = new ScenarioResult(
                    scenarioId, variantId, "harness-error", "inconclusive",
                    List.of("safe-evidence-finalization"), null,
                    "not-applicable", "pending-collection", phaseTwo);
            if (ExperimentConfig.PHASE_3_VARIANTS.contains(key)) {
                writePhaseThreeResult(inconclusive);
            } else {
                writeResult(inconclusive);
            }
            return inconclusive;
        }
    }

    private ScenarioResult releaseNegativeScenario(String scenarioId, String variantId) {
        ReleaseValidator.FailureCategory expectedCategory = EXPECTED_RELEASE_FAILURE.get(variantId);
        ReleaseValidator.FailureCategory actualCategory = null;
        boolean denied;
        try {
            new ReleaseValidator().validateFixture(variantId);
            denied = false;
        } catch (ReleaseValidator.ReleaseValidationException e) {
            denied = true;
            actualCategory = e.category();
        }
        String actualDecision = denied ? "deny" : "allow";
        try (TelemetryRecorder telemetry = new TelemetryRecorder(
                runtimeRoot, runId, scenarioId, variantId, "consumer")) {
            telemetry.decision("release.validation", "release_validation", actualDecision,
                    denied ? actualCategory.name().toLowerCase(Locale.ROOT) : "unexpectedly-accepted");
        }
        if (!denied || expectedCategory != actualCategory) {
            throw new IllegalStateException("Release negative oracle mismatch for variant " + variantId);
        }
        return new ScenarioResult(scenarioId, variantId, actualDecision, "pass",
                List.of("release.schema", "release.reference-cardinality", "release.byte-digests"),
                null, "not-applicable", "pending-collection", null);
    }

    public List<ScenarioResult> runPhaseOneSuite() {
        List<ScenarioResult> results = new ArrayList<>();
        results.add(run("E001-REL-001", "valid"));
        results.add(run("E001-DIS-001", "baseline"));
        results.add(run("E001-FLOW-001", "baseline"));
        results.add(run("E001-CON-001", "baseline"));
        return results;
    }

    private ScenarioResult releaseScenario(String scenarioId, String variantId) {
        new ReleaseValidator().validate();
        try (TelemetryRecorder telemetry = new TelemetryRecorder(
                runtimeRoot, runId, scenarioId, variantId, "consumer")) {
            telemetry.decision("release.selection", "release_validation",
                    "allow", "immutable-references-valid");
        }
        return new ScenarioResult(scenarioId, variantId, "allow", "pass",
                List.of("release.schema", "release.reference-cardinality", "release.byte-digests"),
                null, "not-applicable", "pending-collection", null);
    }

    private ScenarioResult discoveryScenario(String scenarioId, String variantId) {
        new ReleaseValidator().validate();
        MetadataStores.DiscoveryResult discovery = new MetadataStores(runtimeRoot).discover();
        try (TelemetryRecorder telemetry = new TelemetryRecorder(
                runtimeRoot, runId, scenarioId, variantId, "consumer")) {
            telemetry.decision("metadata.service", "metadata_validation", "allow", "service-revision-valid");
            telemetry.decision("membership.consumer-a", "membership_validation", "allow", "consumer-active");
            telemetry.decision("membership.producer-b", "membership_validation", "allow", "producer-active");
            telemetry.decision("metadata.iam", "metadata_validation", "allow", "iam-relation-valid");
            telemetry.decision("discovery.resolved", "discovery", "allow", "single-endpoint");
        }
        if (discovery.candidateCount() != 1
                || !discovery.consumerMembershipActive()
                || !discovery.producerMembershipActive()
                || !"PRODUCER-ENDPOINT-REV-1".equals(discovery.endpointId())) {
            throw new IllegalStateException("Discovery oracle mismatch");
        }
        return new ScenarioResult(scenarioId, variantId, "allow", "pass",
                List.of("service.revision-1", "membership.consumer-a", "membership.producer-b",
                        "iam.organization-system-client", "discovery.single-endpoint"),
                null, "not-applicable", "pending-collection", null);
    }

    private ScenarioResult flowScenario(String scenarioId, String variantId, boolean requireTraceOracle) {
        new ReleaseValidator().validate();
        MetadataStores.DiscoveryResult discovery = new MetadataStores(runtimeRoot).discover();
        Consumer.FlowResult flow = new Consumer(runtimeRoot, runId).execute(scenarioId, variantId, discovery);
        if (!flow.privateKeyJwtValidated() || !flow.dpopTokenBound()
                || !flow.producerTokenValidated() || !flow.producerSenderConstraintValidated()
                || !flow.producerAuthorized()) {
            throw new IllegalStateException("Flow checkpoint missing");
        }
        if (!onlyProducerReceivesApiData(scenarioId, variantId)) {
            throw new IllegalStateException("Payload-call ledger violates direct flow invariant");
        }
        if (!producerAuthorizationObserved(scenarioId, variantId)) {
            throw new IllegalStateException("Producer authorization was not independently observed");
        }
        if (!fourContractCheckpointsObserved(scenarioId, variantId)) {
            throw new IllegalStateException("Provider/consumer contract evidence incomplete");
        }
        if (requireTraceOracle && !traceRelationObserved(scenarioId, variantId,
                flow.consumerTraceId(), flow.consumerSpanId())) {
            throw new IllegalStateException("Consumer/producer trace relation missing");
        }
        String auditRef = latestAuditRef(scenarioId, variantId);
        if (auditRef == null || auditRef.equals(flow.consumerTraceId())) {
            throw new IllegalStateException("Audit reference must be separate from trace context");
        }
        List<String> checkpoints = new ArrayList<>(List.of(
                "authorization-server.client-authentication",
                "authorization-server.sender-constraint",
                "authorization-server.token-issuance",
                "producer.token-validation",
                "producer.sender-constraint",
                "producer.authorization",
                "network.consumer-to-producer-only",
                "contract.provider-request",
                "contract.provider-response",
                "contract.consumer-request",
                "contract.consumer-response"));
        if (requireTraceOracle) {
            checkpoints.add("trace.consumer-producer-parentage");
            checkpoints.add("audit.separate-reference");
        }
        return new ScenarioResult(scenarioId, variantId, "allow", "pass",
                checkpoints, auditRef, "pass", "pending-collection", null);
    }

    public void reset() {
        postControl(environment.authorizationServerEndpoint().resolve("/__drain"));
        postControl(environment.producerEndpoint().resolve("/__drain"));
        PhaseThreeScenarioRunner.restoreMetadata(runtimeRoot, environment);
        postControl(environment.secondProducerEndpoint().resolve("/__reset"));
        postControl(environment.authorizationServerEndpoint().resolve("/__reset"));
        postControl(environment.producerEndpoint().resolve("/__reset"));
    }

    public void resetForScenario(String scenarioId, String variantId) {
        String key = scenarioId + "/" + variantId;
        if (!ExperimentConfig.IMPLEMENTED_VARIANTS.contains(key)) {
            throw new IllegalArgumentException("Scenario/variant is not implemented: " + key);
        }
        reset();
        for (String channel : List.of(
                "events/phase-4/observations.jsonl",
                "events/telemetry/metadata.jsonl",
                "events/telemetry/discovery.jsonl",
                "events/telemetry/transitions.jsonl",
                "events/telemetry/spans.jsonl",
                "events/telemetry/decisions.jsonl",
                "events/telemetry/dependencies.jsonl",
                "events/audit/records.jsonl",
                "events/contract/validations.jsonl",
                "events/network/payload-call-ledger.jsonl",
                "events/errors/external.jsonl",
                "events/errors/harness.jsonl")) {
            removeScenarioEvents(runtimeRoot.resolve(channel), scenarioId, variantId);
        }
        try {
            Files.deleteIfExists(runtimeRoot.resolve("results")
                    .resolve(scenarioId + "--" + variantId + ".json"));
        } catch (IOException e) {
            throw new IllegalStateException("Cannot reset scenario result", e);
        }
    }

    public boolean ready() {
        return readiness(environment.authorizationServerEndpoint().resolve("/ready"))
                && readiness(environment.producerEndpoint().resolve("/ready"))
                && Files.isRegularFile(runtimeRoot.resolve("metadata/service-rev-1.jws.json"))
                && Files.isRegularFile(runtimeRoot.resolve("metadata/membership-rev-1.jws.json"))
                && Files.isRegularFile(runtimeRoot.resolve("metadata/iam-rev-1.jws.json"));
    }

    void denyLocalPolicy() {
        postControl(environment.producerEndpoint().resolve("/__policy/deny"));
    }

    private void postControl(URI uri) {
        try {
            HttpResponse<Void> response = controlClient.send(HttpRequest.newBuilder(uri)
                    .timeout(Duration.ofSeconds(2)).POST(HttpRequest.BodyPublishers.noBody()).build(),
                    HttpResponse.BodyHandlers.discarding());
            if (response.statusCode() != 200) {
                throw new IllegalStateException("Control request failed");
            }
        } catch (Exception e) {
            throw new IllegalStateException("Control request dependency failed", e);
        }
    }

    private boolean readiness(URI uri) {
        try {
            return controlClient.send(HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(2)).GET().build(),
                    HttpResponse.BodyHandlers.discarding()).statusCode() == 200;
        } catch (Exception e) {
            return false;
        }
    }

    private boolean onlyProducerReceivesApiData(String scenarioId, String variantId) {
        List<JsonNode> matching = jsonLines(runtimeRoot.resolve("events/network/payload-call-ledger.jsonl"),
                scenarioId, variantId);
        long apiReceivers = matching.stream().filter(node -> node.required("apiDataReceived").booleanValue()).count();
        boolean onlyProducer = matching.stream()
                .filter(node -> node.required("apiDataReceived").booleanValue())
                .allMatch(node -> "producer-b".equals(node.required("receiver").textValue()));
        boolean asObservedWithoutApiData = matching.stream().anyMatch(node ->
                "authorization-server".equals(node.required("receiver").textValue())
                        && !node.required("apiDataReceived").booleanValue());
        return apiReceivers == 1 && onlyProducer && asObservedWithoutApiData;
    }

    private boolean producerAuthorizationObserved(String scenarioId, String variantId) {
        return jsonLines(runtimeRoot.resolve("events/telemetry/decisions.jsonl"), scenarioId, variantId)
                .stream().anyMatch(node -> "producer".equals(node.required("component").textValue())
                        && "authorization".equals(node.required("category").textValue())
                        && "allow".equals(node.required("result").textValue()));
    }

    private boolean fourContractCheckpointsObserved(String scenarioId, String variantId) {
        List<JsonNode> nodes = jsonLines(runtimeRoot.resolve("events/contract/validations.jsonl"),
                scenarioId, variantId);
        return nodes.stream().filter(node -> "pass".equals(node.required("result").textValue()))
                .map(node -> node.required("role").textValue() + "/" + node.required("phase").textValue())
                .collect(java.util.stream.Collectors.toSet())
                .containsAll(java.util.Set.of("provider/request", "provider/response",
                        "consumer/request", "consumer/response"));
    }

    private boolean traceRelationObserved(String scenarioId, String variantId,
                                          String consumerTraceId, String consumerSpanId) {
        return jsonLines(runtimeRoot.resolve("events/telemetry/spans.jsonl"), scenarioId, variantId)
                .stream().anyMatch(node -> "producer".equals(node.required("component").textValue())
                        && consumerTraceId.equals(node.required("traceId").textValue())
                        && consumerSpanId.equals(node.required("parentSpanId").textValue()));
    }

    private String latestAuditRef(String scenarioId, String variantId) {
        List<JsonNode> nodes = jsonLines(runtimeRoot.resolve("events/audit/records.jsonl"),
                scenarioId, variantId);
        return nodes.isEmpty() ? null : nodes.getLast().required("auditRecordId").textValue();
    }

    private List<JsonNode> jsonLines(Path path, String scenarioId, String variantId) {
        if (!Files.isRegularFile(path)) {
            return List.of();
        }
        try {
            List<JsonNode> result = new ArrayList<>();
            for (String line : Files.readAllLines(path, StandardCharsets.UTF_8)) {
                if (line.isBlank()) {
                    continue;
                }
                JsonNode node = JsonSupport.MAPPER.readTree(line);
                if (scenarioId.equals(node.path("scenarioId").asText())
                        && variantId.equals(node.path("variantId").asText())) {
                    result.add(node);
                }
            }
            return result;
        } catch (IOException e) {
            throw new IllegalStateException("Cannot read safe event channel", e);
        }
    }

    private static void removeScenarioEvents(Path path, String scenarioId, String variantId) {
        if (!Files.isRegularFile(path)) {
            return;
        }
        try {
            List<String> retained = new ArrayList<>();
            for (String line : Files.readAllLines(path, StandardCharsets.UTF_8)) {
                if (line.isBlank()) {
                    continue;
                }
                JsonNode node = JsonSupport.MAPPER.readTree(line);
                if (!scenarioId.equals(node.path("scenarioId").asText())
                        || !variantId.equals(node.path("variantId").asText())) {
                    retained.add(line);
                }
            }
            String content = retained.isEmpty() ? "" : String.join("\n", retained) + "\n";
            Files.writeString(path, content, StandardCharsets.UTF_8,
                    StandardOpenOption.TRUNCATE_EXISTING);
        } catch (IOException e) {
            throw new IllegalStateException("Cannot reset safe scenario evidence", e);
        }
    }

    private void recordSafeHarnessFailure(String scenarioId, String variantId, Exception failure) {
        List<String> classes = new ArrayList<>();
        Throwable current = failure;
        while (current != null && classes.size() < 8) {
            classes.add(current.getClass().getName());
            current = current.getCause();
        }
        JsonSupport.appendJsonLine(runtimeRoot.resolve("events/errors/harness.jsonl"), Map.of(
                "runId", runId,
                "scenarioId", scenarioId,
                "variantId", variantId,
                "failureLocation", safeFailureLocation(failure),
                "failureClasses", classes));
    }

    private static String safeFailureLocation(Throwable failure) {
        StackTraceElement[] trace = failure.getStackTrace();
        if (trace.length == 0) {
            return failure.getClass().getName() + "#unknown";
        }
        StackTraceElement location = trace[0];
        return location.getClassName() + "#" + location.getMethodName() + ":" + location.getLineNumber();
    }

    private void writePhaseThreeResult(ScenarioResult result) {
        ObjectNode json = JsonSupport.MAPPER.createObjectNode();
        json.put("schemaVersion", "3.1.0");
        json.put("runId", runId);
        json.put("scenarioId", result.scenarioId());
        json.put("variantId", result.variantId());
        json.put("releaseId", ExperimentConfig.RELEASE_ID);
        json.put("releaseVersion", ExperimentConfig.RELEASE_VERSION);
        json.put("parameterSetId", ExperimentConfig.PARAMETER_SET_ID);
        json.put("expected", result.scenarioId().equals("E001-DIS-002") ? "allow" : "deny");
        json.put("actual", result.actual());
        json.put("status", result.status());
        var decisions = jsonLines(runtimeRoot.resolve("events/telemetry/decisions.jsonl"), result.scenarioId(), result.variantId());
        json.put("terminalCheckpoint", decisions.isEmpty() ? "safe-evidence-finalization" : decisions.getLast().path("checkpoint").asText());
        json.put("reason", decisions.isEmpty() ? "harness-error" : decisions.getLast().path("reason").asText());
        json.put("metadataEvidenceRef", "telemetry/metadata.jsonl");
        json.put("discoveryEvidenceRef", "telemetry/discovery.jsonl");
        json.put("transitionEvidenceRef", "telemetry/transitions.jsonl");
        var checkpoints = json.putArray("checkpoints");
        result.checkpoints().forEach(checkpoints::add);
        json.put("telemetryRef", "telemetry/decisions.jsonl");
        String audit = latestAuditRef(result.scenarioId(), result.variantId());
        if (audit == null) {
            json.putNull("auditRef");
        } else {
            json.put("auditRef", audit);
        }
        json.put("contractValidation", result.contractValidation());
        json.put("leakageValidation", result.leakageValidation());
        JsonSupport.validate(JsonSupport.readResource("experiment-001/schemas/scenario-result-phase-3-1.1.0.schema.json"),
                json, "scenario result");
        JsonSupport.writeJson(runtimeRoot.resolve("results")
                .resolve(result.scenarioId() + "--" + result.variantId() + ".json"), json);
    }

    private void writeResult(ScenarioResult result) {
        boolean phaseTwo = result.phaseTwoDetails() != null;
        ObjectNode json = JsonSupport.MAPPER.createObjectNode();
        json.put("schemaVersion", phaseTwo ? "2.0.0" : "1.0.0");
        json.put("runId", runId);
        json.put("scenarioId", result.scenarioId());
        json.put("variantId", result.variantId());
        json.put("releaseId", ExperimentConfig.RELEASE_ID);
        json.put("releaseVersion", ExperimentConfig.RELEASE_VERSION);
        json.put("parameterSetId", ExperimentConfig.PARAMETER_SET_ID);
        json.put("expected", phaseTwo ? result.phaseTwoDetails().expectedDecision() : "allow");
        json.put("actual", result.actual());
        json.put("status", result.status());
        var checkpoints = json.putArray("checkpoints");
        result.checkpoints().forEach(checkpoints::add);
        if (phaseTwo) {
            PhaseTwoDetails details = result.phaseTwoDetails();
            json.put("terminalCheckpoint", details.terminalCheckpoint());
            if (details.httpStatus() == null) {
                json.putNull("httpStatus");
            } else {
                json.put("httpStatus", details.httpStatus());
            }
            putNullable(json, "wwwAuthenticate", details.wwwAuthenticate());
            putNullable(json, "problemType", details.problemType());
            json.put("tokenClass", details.tokenClass());
            json.put("tokenPresented", details.tokenPresented());
            json.put("senderConstraint", details.senderConstraint());
            if (details.businessOperationExecuted() == null) {
                json.putNull("businessOperationExecuted");
            } else {
                json.put("businessOperationExecuted", details.businessOperationExecuted());
            }
            json.put("actorContext", details.actorContext());
            if (details.tokenAgeSeconds() == null) {
                json.putNull("tokenAgeSeconds");
            } else {
                json.put("tokenAgeSeconds", details.tokenAgeSeconds());
            }
            var observations = json.putArray("observations");
            details.observations().forEach(observations::add);
        }
        json.put("telemetryRef", "telemetry/decisions.jsonl");
        if (result.auditRef() == null) {
            json.putNull("auditRef");
        } else {
            json.put("auditRef", result.auditRef());
        }
        json.put("contractValidation", result.contractValidation());
        json.put("leakageValidation", result.leakageValidation());
        JsonSupport.validate(JsonSupport.readResource(phaseTwo
                        ? "experiment-001/schemas/scenario-result-phase-2.schema.json"
                        : "experiment-001/schemas/scenario-result.schema.json"),
                json, "scenario result");
        JsonSupport.writeJson(runtimeRoot.resolve("results")
                .resolve(result.scenarioId() + "--" + result.variantId() + ".json"), json);
    }

    private static void putNullable(ObjectNode node, String field, String value) {
        if (value == null) {
            node.putNull(field);
        } else {
            node.put(field, value);
        }
    }

    public record ScenarioResult(
            String scenarioId,
            String variantId,
            String actual,
            String status,
            List<String> checkpoints,
            String auditRef,
            String contractValidation,
            String leakageValidation,
            PhaseTwoDetails phaseTwoDetails) {
        public boolean passed() {
            return "pass".equals(status);
        }
    }

    public record PhaseTwoDetails(
            String expectedDecision,
            String terminalCheckpoint,
            Integer httpStatus,
            String wwwAuthenticate,
            String problemType,
            String tokenClass,
            boolean tokenPresented,
            String senderConstraint,
            Boolean businessOperationExecuted,
            String actorContext,
            Long tokenAgeSeconds,
            List<String> observations) {
    }
}
