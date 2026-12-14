package se.skltpnext.experiment001.evidence;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import se.skltpnext.experiment001.ExperimentConfig;
import se.skltpnext.experiment001.release.ExperimentRelease;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

import static com.fasterxml.jackson.databind.node.BooleanNode.FALSE;
import static com.fasterxml.jackson.databind.node.BooleanNode.TRUE;
import static se.skltpnext.experiment001.release.ExperimentRelease.CORE;
import static se.skltpnext.experiment001.release.ExperimentRelease.MEDIA;

/** Summarize only the allowlisted results of the existing per-scenario validators. */
public final class ExtendedSuiteEvidence {
    public enum Step {
        ASSERTION("authn", "E001-AUTHN-001", CORE, ClientAssertionOracle.variants()),
        PROOF("dpop", "E001-DPOP-001", CORE, DpopOracle.variants()),
        CONTRACT("media", MediaTypeOracle.SCENARIO, MEDIA, Set.copyOf(MediaTypeOracle.VARIANTS)),
        TRACE("trace", TraceBoundaryOracle.SCENARIO, CORE, Set.copyOf(TraceBoundaryOracle.VARIANTS)),
        SEPARATION("separation", TraceSeparationOracle.SCENARIO, CORE, Set.copyOf(TraceSeparationOracle.VARIANTS)),
        CONTROL("media", MediaTypeOracle.SCENARIO, CORE, Set.copyOf(MediaTypeOracle.VARIANTS));

        public final String command;
        public final String scenario;
        public final ExperimentRelease release;
        public final Set<String> variants;

        Step(String command, String scenario, ExperimentRelease release, Set<String> variants) {
            this.command = command;
            this.scenario = scenario;
            this.release = release;
            this.variants = variants;
        }

        public String run(String suite) {
            return suite + "-" + (this == CONTROL ? "control" : command);
        }

        public Path evidence(Path base, String suite) {
            return base.resolve(command + "-evidence").resolve(run(suite) + (captures() ? "" : ".json"));
        }

        private boolean captures() { return this == ASSERTION || this == PROOF; }
    }

    public record Result(String runId, String scenarioId, String releaseVersion, int runExit, int validationExit,
                         Map<String, String> variants, int channels, long hits, String evidenceSha256,
                         boolean privateRemoved, String status) { }

    public record Report(String suiteId, String sourceCommit, boolean dirty, String parameterSetId,
                         List<Result> scenarios, Result negativeControl, int passedVariants, String status) { }

    private final String suite;
    private final String commit = EvidenceCollector.git("rev-parse", "HEAD").trim();
    private final boolean dirty = !EvidenceCollector.git("status", "--porcelain").isBlank();
    private final List<Result> results = new ArrayList<>();
    private Result control;

    public ExtendedSuiteEvidence(String suite) { this.suite = suite; }

    public void add(Step step, Result result) {
        if (control != null || Step.values()[results.size()] != step || !step.run(suite).equals(result.runId())
                || !step.scenario.equals(result.scenarioId()) || !step.release.version().equals(result.releaseVersion()))
            throw new IllegalStateException("Unexpected extended result");
        if (!result.status().equals("inconclusive")) require(result.variants().keySet().equals(step.variants));
        if (step == Step.CONTROL) control = result;
        else results.add(result);
    }

    public Report report() {
        int passed = results.stream().mapToInt(r -> (int) r.variants().values().stream().filter("pass"::equals).count()).sum();
        boolean complete = control != null && results.stream().allMatch(r -> r.privateRemoved() && r.status().equals("pass"))
                && control.privateRemoved() && control.status().equals("expected-failure") && passed == 35;
        boolean failed = results.stream().anyMatch(r -> r.status().equals("fail"))
                || (control != null && control.status().equals("fail"));
        return new Report(suite, commit, dirty, ExperimentConfig.PARAMETER_SET_ID, List.copyOf(results), control,
                passed, complete ? "pass" : failed ? "fail" : "inconclusive");
    }

    /** Called after the separate validation command and cleanup. Digests refer to the public reports only. */
    public Result read(Path base, Step step, int runExit, int validationExit, boolean removed) throws IOException {
        String run = step.run(suite);
        Path file = step.evidence(base, suite);
        Map<String, String> variants = new TreeMap<>();
        int channels = 0;
        long hits = 0;
        String digest;
        boolean expectedControl = false;
        if (step.captures()) {
            var hashes = new TreeMap<String, String>();
            try (var entries = Files.list(file)) {
                if (!entries.map(p -> p.getFileName().toString()).collect(java.util.stream.Collectors.toSet()).equals(step.variants))
                    throw new IllegalStateException("Unexpected capture set");
            }
            for (String id : step.variants) {
                byte[] bytes = Files.readAllBytes(file.resolve(id).resolve("capture.json"));
                var capture = parse(bytes, run);
                JsonSupport.validateResource("experiment-001/schemas/" + step.command + "-capture.schema.json",
                        capture, "Extended capture");
                require(id.equals(capture.required("variant").textValue()));
                variants.put(id, status(capture));
                hashes.put(id, JsonSupport.sha256(bytes));
                for (var channel : capture.required("channels")) {
                    channels++;
                    hits += channel.required("hitCount").longValue();
                }
            }
            digest = JsonSupport.sha256(JsonSupport.MAPPER.writeValueAsBytes(hashes));
        } else {
            byte[] bytes = Files.readAllBytes(file);
            digest = JsonSupport.sha256(bytes);
            var report = parse(bytes, run);
            JsonSupport.validateResource("experiment-001/schemas/" + step.command + "-report-phase-7.schema.json",
                    report, "Extended report");
            require(step.scenario.equals(report.required("scenarioId").textValue())
                    && step.release.version().equals(report.required("releaseVersion").textValue())
                    && ExperimentConfig.PARAMETER_SET_ID.equals(report.required("parameterSetId").textValue())
                    && commit.equals(report.required("sourceCommit").textValue()) && dirty == report.required("dirty").booleanValue());
            if (validationExit == 0) require(status(report).equals("pass"));
            var rows = report.required("variants");
            require(rows.isObject() && rows.size() == step.variants.size());
            for (String id : step.variants) {
                var row = rows.required(id);
                variants.put(id, status(row));
                if (step == Step.SEPARATION) {
                    var trace = results.getLast();
                    require(trace.runId().equals(row.required("sourceRunId").textValue())
                            && trace.evidenceSha256().equals(row.required("sourceReportSha256").textValue()));
                }
            }
            for (var channel : report.required("channels")) {
                channels++;
                hits += channel.required("hits").longValue();
            }
            expectedControl = step == Step.CONTROL && expectedControl(report);
        }
        boolean passed = runExit == 0 && validationExit == 0 && variants.values().stream().allMatch("pass"::equals);
        String outcome = "inconclusive";
        if (hits != 0) outcome = "fail";
        else if (removed && channels > 0) {
            if (runExit == 1 && validationExit == 1) outcome = expectedControl ? "expected-failure" : "fail";
            if (passed) outcome = step == Step.CONTROL ? "fail" : "pass";
        }
        return new Result(run, step.scenario, step.release.version(), runExit, validationExit,
                variants, channels, hits, digest, removed, outcome);
    }

    static boolean expectedControl(JsonNode report) {
        var rows = report.required("variants");
        var wrong = rows.required("wrong-content-type");
        var accept = rows.required("unacceptable-accept");
        return "fail".equals(status(report)) && "fail".equals(status(wrong))
                && wrong.required("httpStatus").intValue() == 415 && wrong.required("documented").equals(FALSE)
                && wrong.required("providerPassed").equals(FALSE) && wrong.required("consumerPassed").equals(FALSE)
                && wrong.required("problemMatches").equals(TRUE) && wrong.required("deniedBeforeRead").equals(TRUE)
                && wrong.required("recoveryPassed").equals(TRUE) && "pass".equals(status(accept))
                && accept.required("httpStatus").intValue() == 406;
    }

    static JsonNode parse(byte[] bytes, String run) throws IOException {
        var node = JsonSupport.MAPPER.reader().with(DeserializationFeature.FAIL_ON_READING_DUP_TREE_KEY)
                .with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS).readTree(bytes);
        require(run.equals(node.required("runId").textValue()));
        return node;
    }

    private static String status(JsonNode row) {
        String status = row.required("status").textValue();
        require(Set.of("pass", "fail", "inconclusive").contains(status));
        return status;
    }

    private static void require(boolean valid) {
        if (!valid) throw new IllegalStateException("Inconsistent extended evidence");
    }
}
