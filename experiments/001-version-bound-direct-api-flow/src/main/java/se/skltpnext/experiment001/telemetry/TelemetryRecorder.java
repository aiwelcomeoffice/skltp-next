package se.skltpnext.experiment001.telemetry;

import io.opentelemetry.api.OpenTelemetry;
import io.opentelemetry.api.trace.Span;
import io.opentelemetry.api.trace.Tracer;
import io.opentelemetry.context.Context;
import io.opentelemetry.context.propagation.TextMapGetter;
import io.opentelemetry.context.propagation.TextMapSetter;
import io.opentelemetry.sdk.OpenTelemetrySdk;
import io.opentelemetry.sdk.trace.SdkTracerProvider;
import io.opentelemetry.sdk.trace.data.SpanData;
import io.opentelemetry.sdk.trace.export.SimpleSpanProcessor;
import io.opentelemetry.sdk.testing.exporter.InMemorySpanExporter;
import io.opentelemetry.api.trace.StatusCode;
import io.opentelemetry.api.trace.SpanKind;
import io.opentelemetry.api.trace.propagation.W3CTraceContextPropagator;
import se.skltpnext.experiment001.ExperimentConfig;
import se.skltpnext.experiment001.evidence.JsonSupport;
import se.skltpnext.experiment001.release.ExperimentRelease;
import se.skltpnext.experiment001.contract.ContractValidators;

import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public final class TelemetryRecorder implements AutoCloseable {
    private static final Set<String> DECISION_FIELDS = Set.of(
            "runId", "scenarioId", "variantId", "releaseId", "component", "checkpoint",
            "category", "result", "reason", "policyVersion", "endpointId", "decisionRef");
    private final Path runtimeRoot;
    private final String runId;
    private final ExperimentRelease release;
    private final String scenarioId;
    private final String variantId;
    private final String component;
    private final InMemorySpanExporter exporter;
    private final SdkTracerProvider tracerProvider;
    private final OpenTelemetry openTelemetry;
    private final Tracer tracer;

    public TelemetryRecorder(Path runtimeRoot, String runId, String scenarioId,
                             String variantId, String component) {
        this.runtimeRoot = runtimeRoot;
        this.runId = runId;
        this.release = ExperimentRelease.forRuntime(runtimeRoot);
        this.scenarioId = scenarioId;
        this.variantId = variantId;
        this.component = component;
        exporter = InMemorySpanExporter.create();
        tracerProvider = SdkTracerProvider.builder()
                .addSpanProcessor(SimpleSpanProcessor.create(exporter))
                .build();
        openTelemetry = OpenTelemetrySdk.builder()
                .setTracerProvider(tracerProvider)
                .setPropagators(io.opentelemetry.context.propagation.ContextPropagators.create(
                        W3CTraceContextPropagator.getInstance()))
                .build();
        tracer = openTelemetry.getTracer("se.skltpnext.experiment001", "1.0.0");
    }

    public Span startConsumerSpan(String traceparent) {
        Map<String, String> carrier = Map.of("traceparent", traceparent);
        Context extracted = openTelemetry.getPropagators().getTextMapPropagator()
                .extract(Context.root(), carrier, MAP_GETTER);
        return tracer.spanBuilder("consumer.direct-read")
                .setParent(extracted)
                .setSpanKind(SpanKind.CLIENT)
                .setAttribute("experiment.run_id", runId)
                .setAttribute("experiment.scenario_id", scenarioId)
                .setAttribute("experiment.variant_id", variantId)
                .setAttribute("experiment.release_id", ExperimentConfig.RELEASE_ID)
                .setAttribute("experiment.component", component)
                .startSpan();
    }

    public Span startServerSpan(Map<String, List<String>> headers) {
        // Local v00 profile. Only one parent can cross this boundary, never vendor state.
        var parents = headerValues(headers, "traceparent");
        String parent = parents.size() == 1 ? parents.getFirst() : "";
        Context extracted = Context.root();
        if (parent.length() == 55 && parent.startsWith("00-")) {
            extracted = openTelemetry.getPropagators().getTextMapPropagator()
                    .extract(Context.root(), Map.of("traceparent", parent), MAP_GETTER);
        }
        Span span = tracer.spanBuilder("producer.synthetic-read")
                .setParent(extracted)
                .setSpanKind(SpanKind.SERVER)
                .setAttribute("experiment.run_id", runId)
                .setAttribute("experiment.scenario_id", scenarioId)
                .setAttribute("experiment.variant_id", variantId)
                .setAttribute("experiment.release_id", ExperimentConfig.RELEASE_ID)
                .setAttribute("experiment.component", component)
                .startSpan();
        if ("E001-OBS-003".equals(scenarioId)) {
            observeBoundary(span, extracted, parent, headerValues(headers, "tracestate"));
        }
        return span;
    }

    private static List<String> headerValues(Map<String, List<String>> headers, String name) {
        return headers.entrySet().stream().filter(e -> name.equalsIgnoreCase(e.getKey()))
                .flatMap(e -> e.getValue().stream()).toList();
    }

    private void observeBoundary(Span span, Context extracted, String parent, List<String> states) {
        boolean valid = Span.fromContext(extracted).getSpanContext().isValid();
        String reason = valid ? (states.isEmpty() ? "valid" : "external-state-disallowed")
                : parent.length() > 55 ? "oversized"
                : parent.startsWith("00-" + "0".repeat(32) + "-") ? "zero-trace-id" : "malformed";
        // Probe actual SDK injection into an empty carrier, without adding a network hop.
        var outbound = new HashMap<String, String>();
        inject(Context.root().with(span), outbound);
        JsonSupport.appendJsonLine(runtimeRoot.resolve("private/trace.jsonl"), Map.of(
                "runId", runId, "scenarioId", scenarioId, "variantId", variantId,
                "component", component, "reason", reason,
                "parentDigest", digest(parent), "stateDigest", digest(String.join(",", states)),
                "stateEmpty", span.getSpanContext().getTraceState().isEmpty(),
                "parentOnly", outbound.keySet().equals(Set.of("traceparent")),
                "outboundDigest", digest(outbound.getOrDefault("traceparent", ""))));
    }

    private static String digest(String value) {
        return JsonSupport.sha256(value.getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }

    public void inject(Context context, Map<String, String> headers) {
        openTelemetry.getPropagators().getTextMapPropagator().inject(context, headers, MAP_SETTER);
    }

    public void endAndExport(Span span, boolean success) {
        span.setStatus(success ? StatusCode.OK : StatusCode.ERROR);
        span.end();
        tracerProvider.forceFlush().join(5, java.util.concurrent.TimeUnit.SECONDS);
        for (SpanData data : exporter.getFinishedSpanItems()) {
            Map<String, Object> safe = new java.util.LinkedHashMap<>();
            safe.put("runId", runId);
            safe.put("scenarioId", scenarioId);
            safe.put("variantId", variantId);
            safe.put("releaseId", ExperimentConfig.RELEASE_ID);
            safe.put("component", component);
            safe.put("name", data.getName());
            safe.put("traceId", data.getTraceId());
            safe.put("spanId", data.getSpanId());
            safe.put("parentSpanId", data.getParentSpanId());
            if ("E001-OBS-003".equals(scenarioId))
                safe.put("traceFlags", data.getSpanContext().getTraceFlags().asHex());
            safe.put("status", data.getStatus().getStatusCode().name().toLowerCase());
            JsonSupport.appendJsonLine(runtimeRoot.resolve("events/telemetry/spans.jsonl"), safe);
        }
        exporter.reset();
    }

    public void warmUpWithoutEvidence() {
        Span span = startServerSpan(Map.of(
                "traceparent", List.of("00-aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa-bbbbbbbbbbbbbbbb-01")));
        span.end();
        tracerProvider.forceFlush().join(5, java.util.concurrent.TimeUnit.SECONDS);
        exporter.reset();
    }

    public void decision(String checkpoint, String category, String result, String reason) {
        decision(checkpoint, category, result, reason, ExperimentConfig.POLICY_VERSION);
    }

    public void decision(String checkpoint, String category, String result, String reason,
                         String policyVersion) {
        Map<String, Object> event = new java.util.LinkedHashMap<>();
        event.put("runId", runId);
        event.put("scenarioId", scenarioId);
        event.put("variantId", variantId);
        event.put("releaseId", ExperimentConfig.RELEASE_ID);
        event.put("component", component);
        event.put("checkpoint", checkpoint);
        event.put("category", category);
        event.put("result", result);
        event.put("reason", reason);
        if ("authorization".equals(category)) {
            event.put("policyVersion", policyVersion);
            if ("E001-OBS-004".equals(scenarioId))
                event.put("decisionRef", "DECISION-" + UUID.randomUUID());
        }
        ObservationContext.guard(runtimeRoot, event);
        writeAllowlisted(runtimeRoot.resolve("events/telemetry/decisions.jsonl"), event, DECISION_FIELDS);
        var observation = ObservationContext.read(runtimeRoot);
        if (observation != null && Set.of("client_authentication", "token_validation", "sender_constraint", "authorization").contains(category)) {
            var common = ObservationContext.common(observation, runId, component, checkpoint, category, result, reason, policyVersion);
            String decisionRef = "DECISION-" + UUID.randomUUID();
            String auditRef = new AuditRecorder().write(runtimeRoot, common, decisionRef);
            Span span = tracer.spanBuilder("observation." + checkpoint).startSpan();
            var observed = new java.util.LinkedHashMap<String, Object>(common);
            observed.put("decisionRef", decisionRef); observed.put("auditRef", auditRef);
            observed.put("traceId", span.getSpanContext().getTraceId());
            observed.put("spanId", span.getSpanContext().getSpanId());
            JsonSupport.validateResource("experiment-001/schemas/decision-phase-5.schema.json",
                    JsonSupport.MAPPER.valueToTree(observed), "OBS decision");
            JsonSupport.appendJsonLine(runtimeRoot.resolve("events/telemetry/observations.jsonl"), observed);
            endAndExport(span, result.equals("allow"));
        }
    }

    public void metadata(String family, int revision, long age, long ttl, long max,
                         String cacheState, String result, String reason,
                         java.time.Instant activated, java.time.Instant observed, java.time.Instant fetched) {
        Map<String, Object> event = new java.util.LinkedHashMap<>();
        event.put("runId", runId); event.put("scenarioId", scenarioId); event.put("variantId", variantId);
        event.put("component", component); event.put("family", family); event.put("revision", revision);
        event.put("fetchedAt", fetched.toString());
        event.put("cacheAgeMillis", java.time.Duration.between(fetched, observed).toMillis());
        event.put("ageMillis", age); event.put("ttlMillis", ttl); event.put("maxStalenessMillis", max);
        event.put("cacheState", cacheState); event.put("result", result); event.put("reason", reason);
        event.put("authorityRef", "metadata-" + family); event.put("keyRole", "metadata-provenance");
        event.put("activatedAt", activated.toString()); event.put("observedAt", observed.toString());
        event.put("propagationMillis", java.time.Duration.between(activated, observed).toMillis());
        schemaEvent("metadata", event);
    }

    public void discovery(int count, String result, String reason, String endpointId, int revision) {
        Map<String, Object> event = new java.util.LinkedHashMap<>();
        event.put("runId", runId); event.put("scenarioId", scenarioId); event.put("variantId", variantId);
        event.put("component", component); event.put("lookupRef", "E001-ORG-B-API-" + release.version() + "-LOCAL");
        event.put("candidateCount", count); event.put("result", result); event.put("reason", reason);
        event.put("endpointId", endpointId); event.put("endpointRevision", revision);
        schemaEvent("discovery", event);
    }

    private void schemaEvent(String channel, Map<String, Object> event) {
        JsonSupport.validateResource("experiment-001/schemas/" + channel + "-event-phase-3.schema.json",
                JsonSupport.MAPPER.valueToTree(event), channel + " event");
        JsonSupport.appendJsonLine(runtimeRoot.resolve("events/telemetry/" + channel + ".jsonl"), event);
    }

    public void contract(String role, String phase, String result) {
        // Preserve the frozen core evidence format. Each extended read identifies the loaded validator.
        String validator = role.equals("binding") ? "release-contract-binding-1.0.0" : "kappa-2.0.5";
        if (Set.of("E001-CON-003", "E001-OBS-003", "E001-OBS-004",
                "E002-AS-001", "E002-AS-002", "E002-AS-003", "E002-AS-004").contains(scenarioId))
            validator = ContractValidators.kappaId();
        JsonSupport.appendJsonLine(runtimeRoot.resolve("events/contract/validations.jsonl"), Map.of(
                "runId", runId,
                "scenarioId", scenarioId,
                "variantId", variantId,
                "role", role,
                "phase", phase,
                "contractId", ExperimentConfig.CONTRACT_ID,
                "contractVersion", release.version(),
                "validator", validator,
                "result", result));
    }

    public void dependency(String dependency, String result, long durationMillis) {
        Map<String, Object> event = new java.util.LinkedHashMap<>();
        event.put("runId", runId); event.put("scenarioId", scenarioId); event.put("variantId", variantId);
        event.put("dependency", dependency); event.put("attempts", 1); event.put("result", result);
        event.put("durationBucket", durationMillis < 100 ? "under-100ms" : "100ms-or-more");
        event.put("durationMillis", durationMillis);
        event.put("timeoutMillis", Set.of("service", "membership", "iam").contains(dependency) ? 100 : 300);
        event.put("retryBudgetMillis", 350);
        ObservationContext.guard(runtimeRoot, event);
        JsonSupport.appendJsonLine(runtimeRoot.resolve("events/telemetry/dependencies.jsonl"), event);
    }

    public void network(String sender, String receiver, String listenerId,
                        String method, String pathTemplate, boolean apiDataReceived) {
        JsonSupport.appendJsonLine(runtimeRoot.resolve("events/network/payload-call-ledger.jsonl"), Map.of(
                "runId", runId,
                "scenarioId", scenarioId,
                "variantId", variantId,
                "sender", sender,
                "receiver", receiver,
                "listenerId", listenerId,
                "method", method,
                "pathTemplate", pathTemplate,
                "apiDataReceived", apiDataReceived));
    }

    public String audit(String checkpoint, String result, String reason) {
        return audit(checkpoint, result, reason, ExperimentConfig.POLICY_VERSION);
    }

    public String audit(String checkpoint, String result, String reason, String policyVersion) {
        String auditId = "AUDIT-" + UUID.randomUUID();
        Map<String, Object> record = new java.util.LinkedHashMap<>();
        record.put("auditRecordId", auditId);
        record.put("runId", runId);
        record.put("scenarioId", scenarioId);
        record.put("variantId", variantId);
        record.put("decidingParty", component.equals("producer") ? "producer-b" : component);
        record.put("organizationRef", "ORG_A");
        record.put("systemRef", "SYSTEM_A");
        record.put("clientRef", "CLIENT_A");
        record.put("releaseVersion", release.version());
        record.put("policyVersion", policyVersion);
        record.put("checkpoint", checkpoint);
        record.put("result", result);
        record.put("reason", reason);
        JsonSupport.validateResource("experiment-001/schemas/audit-event-phase-3.schema.json", JsonSupport.MAPPER.valueToTree(record), "audit");
        JsonSupport.appendJsonLine(runtimeRoot.resolve("events/audit/records.jsonl"), record);
        return auditId;
    }

    public void externalError(int status, String challengeClass, String problemType) {
        JsonSupport.appendJsonLine(runtimeRoot.resolve("events/errors/external.jsonl"), Map.of(
                "runId", runId,
                "scenarioId", scenarioId,
                "variantId", variantId,
                "component", component,
                "status", status,
                "challengeClass", challengeClass,
                "problemType", problemType));
    }

    private static void writeAllowlisted(Path target, Map<String, Object> value, Set<String> allowlist) {
        if (!allowlist.containsAll(value.keySet())) {
            throw new IllegalArgumentException("Telemetry contains a non-allowlisted field");
        }
        JsonSupport.appendJsonLine(target, value);
    }

    @Override
    public void close() {
        tracerProvider.close();
    }

    private static final TextMapGetter<Map<String, String>> MAP_GETTER =
            (carrier, key) -> carrier == null ? null : carrier.get(key.toLowerCase());

    private static final TextMapSetter<Map<String, String>> MAP_SETTER = Map::put;
}
