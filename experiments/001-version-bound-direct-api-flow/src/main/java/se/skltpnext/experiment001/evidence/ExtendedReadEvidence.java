package se.skltpnext.experiment001.evidence;

import se.skltpnext.experiment001.ExperimentConfig;
import se.skltpnext.experiment001.release.ExperimentRelease;
import se.skltpnext.experiment001.contract.ContractValidators;
import se.skltpnext.experiment001.release.ReleaseValidator;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Function;

import static java.nio.file.StandardOpenOption.CREATE_NEW;

/** Export only a deterministic summary. Validation needs the original runtime until stop. */
public record ExtendedReadEvidence<T extends ExtendedReadEvidence.Outcome>(
        Path root, String run, String name, String scenario, List<String> variantIds, Function<String, T> evaluate) {
    public interface Outcome {
        String status();
        String details();
    }

    public static ExtendedReadEvidence<MediaTypeOracle.Result> media(Path root, String run) {
        return new ExtendedReadEvidence<>(root, run, "media", MediaTypeOracle.SCENARIO,
                MediaTypeOracle.VARIANTS, new MediaTypeOracle(root, run)::evaluate);
    }

    public static ExtendedReadEvidence<TraceBoundaryOracle.Result> trace(Path root, String run) {
        return new ExtendedReadEvidence<>(root, run, "trace", TraceBoundaryOracle.SCENARIO,
                TraceBoundaryOracle.VARIANTS, new TraceBoundaryOracle(root, run)::evaluate);
    }

    public static ExtendedReadEvidence<TraceSeparationOracle.Result> separation(Path root, String run, String source) {
        return new ExtendedReadEvidence<>(root, run, "separation", TraceSeparationOracle.SCENARIO,
                TraceSeparationOracle.VARIANTS, new TraceSeparationOracle(root, run, source)::evaluate);
    }

    public Path observations() { return root.resolve("private/" + name + ".jsonl"); }

    private static final List<String> CHANNELS = List.of(
            "console.log", "events/telemetry/decisions.jsonl",
            "events/telemetry/dependencies.jsonl", "events/telemetry/spans.jsonl",
            "events/telemetry/metadata.jsonl", "events/audit/records.jsonl",
            "events/network/payload-call-ledger.jsonl",
            "events/contract/validations.jsonl");

    public record Channel(String sha256, long hits) { }
    public record Report<T>(String runId, String scenarioId, String sourceCommit, boolean dirty,
                         String pomSha256, String releaseVersion, String releaseSha256,
                         String parameterSetId, String contractVersion,
                         String contractSha256, String validator,
                         Map<String, T> variants,
                         Map<String, Channel> channels, String status) { }

    public void capture(Path file) throws Exception {
        byte[] summary = bytes(recompute());
        Path stage = root.resolve("private/" + name + "-summary.json");
        Files.write(stage, summary, CREATE_NEW);
        if (hits(stage) != 0) throw new IllegalStateException("Unsafe summary");
        Files.createDirectories(file.getParent());
        Files.write(file, summary, CREATE_NEW);
    }

    public Report<T> validate(Path file) {
        try {
            if (Files.isSymbolicLink(file) || !Files.isRegularFile(file)) return null;
            var report = recompute();
            return Arrays.equals(bytes(report), Files.readAllBytes(file)) && hits(file) == 0 ? report : null;
        } catch (Exception incomplete) {
            return null;
        }
    }

    private Report<T> recompute() throws Exception {
        var release = ExperimentRelease.prepared(root, run);
        if (!name.equals("media") && release != ExperimentRelease.CORE)
            throw new IllegalStateException("Trace requires release 1.0.0");
        new ReleaseValidator().validate(release);
        var environment = JsonSupport.MAPPER.readTree(root.resolve("environment.json").toFile());
        if (!release.version().equals(environment.required("releaseVersion").asText())
                || !run.equals(environment.required("runId").asText()))
            throw new IllegalStateException("Read environment does not match the prepared run");
        ClientAssertionChannelCapture.requireCompleteRegistry(Files.readAllBytes(root.resolve("private/canaries.jsonl")));
        var channels = new TreeMap<String, Channel>();
        channels.put(root.relativize(observations()).toString(), scan(observations()));
        try (var paths = Files.walk(root.resolve("events"))) {
            for (var path : paths.toList()) {
                if (Files.isSymbolicLink(path)) throw new IllegalStateException("Symbolic event path");
                if (!Files.isRegularFile(path)) continue;
                String name = root.relativize(path).toString();
                if (!CHANNELS.contains(name) && !name.equals("events/errors/harness.jsonl")
                        && !name.equals("events/errors/external.jsonl"))
                    throw new IllegalStateException("Unknown read event channel");
                channels.put(name, scan(path));
            }
        }
        for (String name : CHANNELS) {
            if (!channels.containsKey(name)) channels.put(name, scan(root.resolve(name)));
        }
        var variants = new TreeMap<String, T>();
        for (String id : variantIds) variants.put(id, evaluate.apply(id));
        var results = variants.values().stream().map(Outcome::status).toList();
        String status = channels.values().stream().anyMatch(c -> c.hits() > 0) ? "fail"
                : channels.containsKey("events/errors/harness.jsonl") || results.contains("inconclusive") ? "inconclusive"
                : results.contains("fail") ? "fail" : "pass";
        return new Report<>(run, scenario, EvidenceCollector.git("rev-parse", "HEAD").trim(),
                !EvidenceCollector.git("status", "--porcelain").isBlank(), JsonSupport.sha256(Path.of("pom.xml")),
                release.version(), JsonSupport.sha256(JsonSupport.readResourceBytes(release.index())),
                ExperimentConfig.PARAMETER_SET_ID,
                release.version(), JsonSupport.sha256(JsonSupport.readResourceBytes(release.contract())),
                ContractValidators.kappaId(), variants, channels, status);
    }

    private Channel scan(Path file) throws Exception {
        if (Files.isSymbolicLink(file) || !Files.isRegularFile(file)) throw new IllegalStateException("Missing channel");
        return new Channel(JsonSupport.sha256(file), hits(file));
    }

    private long hits(Path file) throws Exception {
        return ObservationScanner.hits(ObservationScanner.scan(file, root.resolve("private/canaries.jsonl")));
    }

    private byte[] bytes(Report<T> report) throws Exception {
        JsonSupport.validateResource("experiment-001/schemas/" + name + "-report-phase-7.schema.json",
                JsonSupport.MAPPER.valueToTree(report), "Extended read report");
        return JsonSupport.MAPPER.writeValueAsBytes(report);
    }
}
