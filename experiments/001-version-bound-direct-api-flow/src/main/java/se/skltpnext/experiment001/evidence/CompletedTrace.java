package se.skltpnext.experiment001.evidence;

import com.fasterxml.jackson.databind.JsonNode;
import io.opentelemetry.api.trace.TraceId;
import se.skltpnext.experiment001.ExperimentConfig;
import se.skltpnext.experiment001.release.ExperimentRelease;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;

/** Only the two retained, digest-bound channels of a stopped OBS-003 run are needed. */
public record CompletedTrace(String run, String reportSha256, String traceId, Set<String> traceIds, Set<String> auditIds) {
    public static CompletedTrace load(Path root, String current, String source) {
        ExperimentConfig.validateRunId(source);
        if (source.equals(current) || source.equals(".") || source.equals(".."))
            throw new IllegalArgumentException("Distinct prior run required");
        Path prior = root.resolveSibling(source);
        Path file = prior.getParent().getParent().resolve("trace-evidence").resolve(source + ".json");
        try {
            if (Files.isSymbolicLink(prior) || Files.isSymbolicLink(file)
                    || !Files.notExists(prior.resolve("private"), java.nio.file.LinkOption.NOFOLLOW_LINKS)
                    || ExperimentRelease.prepared(prior, source) != ExperimentRelease.CORE)
                throw new IllegalStateException("Prior run must be stopped");
            byte[] bytes = Files.readAllBytes(file);
            var report = JsonSupport.MAPPER.readTree(bytes);
            JsonSupport.validateResource("experiment-001/schemas/trace-report-phase-7.schema.json", report, "Prior trace report");
            var origin = report.required("variants").required("malformed");
            if (!source.equals(report.required("runId").asText()) || !"pass".equals(report.required("status").asText())
                    || !"restarted".equals(origin.required("action").asText()) || !"pass".equals(origin.required("status").asText()))
                throw new IllegalStateException("Expected successful OBS-003 restart");
            var traceIds = new HashSet<String>();
            var auditIds = new HashSet<String>();
            String selected = null;
            for (String name : java.util.List.of("telemetry/spans.jsonl", "audit/records.jsonl")) {
                Path channel = prior.resolve("events").resolve(name);
                var binding = report.required("channels").required("events/" + name);
                if (Files.isSymbolicLink(channel) || binding.required("hits").asLong() != 0
                        || !JsonSupport.sha256(channel).equals(binding.required("sha256").asText()))
                    throw new IllegalStateException("Prior channel mismatch");
                for (String line : Files.readAllLines(channel)) {
                    JsonNode row = JsonSupport.MAPPER.readTree(line);
                    if (!source.equals(row.required("runId").asText())
                            || !TraceBoundaryOracle.SCENARIO.equals(row.required("scenarioId").asText()))
                        throw new IllegalStateException("Unexpected source event");
                    if (name.equals("audit/records.jsonl")) {
                        auditIds.add(row.required("auditRecordId").asText());
                    } else {
                        String id = row.required("traceId").asText();
                        traceIds.add(id);
                        if ("producer".equals(row.required("component").asText())
                                && "malformed".equals(row.required("variantId").asText())) {
                            if (selected != null || !"ok".equals(row.required("status").asText())
                                    || !"0000000000000000".equals(row.required("parentSpanId").asText()))
                                throw new IllegalStateException("Invalid prior root");
                            selected = id;
                        }
                    }
                }
            }
            if (selected == null || !TraceId.isValid(selected) || auditIds.isEmpty())
                throw new IllegalStateException("Missing source evidence");
            return new CompletedTrace(source, JsonSupport.sha256(bytes), selected, Set.copyOf(traceIds), Set.copyOf(auditIds));
        } catch (java.io.IOException e) {
            throw new IllegalStateException("Cannot verify source evidence", e);
        }
    }
}
