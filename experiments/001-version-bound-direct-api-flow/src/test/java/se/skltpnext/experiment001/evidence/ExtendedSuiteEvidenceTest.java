package se.skltpnext.experiment001.evidence;

import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import se.skltpnext.experiment001.ExperimentConfig;
import se.skltpnext.experiment001.evidence.ExtendedSuiteEvidence.Result;
import se.skltpnext.experiment001.evidence.ExtendedSuiteEvidence.Step;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Map;
import java.util.TreeMap;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ExtendedSuiteEvidenceTest {
    private static final String ID = "synthetic";
    private final ExtendedSuiteEvidence evidence = new ExtendedSuiteEvidence(ID);
    @TempDir Path base;

    @Test
    void requiresTheWholePlanAndKeepsTheControlOutsideThe35() {
        assertEquals("inconclusive", evidence.report().status());
        for (Step step : Step.values()) {
            assertEquals("inconclusive", evidence.report().status());
            evidence.add(step, successful(step));
        }
        var report = evidence.report();
        assertEquals("pass", report.status());
        assertEquals(35, report.passedVariants());
        assertEquals(5, report.scenarios().size());
        assertEquals("1.0.1", report.scenarios().get(2).releaseVersion());
        assertEquals("1.0.0", report.negativeControl().releaseVersion());
        assertThrows(IllegalStateException.class, () -> evidence.add(Step.CONTROL, successful(Step.CONTROL)));
    }

    @Test
    void rejectsMissingReplacedAndDuplicateResults() {
        var result = successful(Step.ASSERTION);
        result.variants().remove("expired");
        assertThrows(IllegalStateException.class, () -> evidence.add(Step.ASSERTION, result));
        result.variants().put("other", "pass");
        assertThrows(IllegalStateException.class, () -> evidence.add(Step.ASSERTION, result));
        assertThrows(IllegalStateException.class, () -> evidence.add(Step.PROOF, successful(Step.PROOF)));
        evidence.add(Step.ASSERTION, successful(Step.ASSERTION));
        assertThrows(IllegalStateException.class, () -> evidence.add(Step.ASSERTION, successful(Step.ASSERTION)));
        assertEquals("inconclusive", evidence.report().status());
    }

    @Test
    void rejectsDuplicateKeysTrailingDataAndForeignRuns() {
        for (String invalid : new String[]{
                """
                {"runId":"synthetic","variants":{"expired":"fail","expired":"pass"}}
                """,
                """
                {"runId":"synthetic"} {}
                """}) {
            assertThrows(IOException.class, () -> ExtendedSuiteEvidence.parse(invalid.getBytes(StandardCharsets.UTF_8), ID));
        }
        assertThrows(IllegalStateException.class, () -> ExtendedSuiteEvidence.parse(
                JsonSupport.MAPPER.writeValueAsBytes(Map.of("runId", "other")), ID));
    }

    @Test
    void controlNeedsTheSpecificFailureBothExitsCleanChannelsAndCleanup() throws IOException {
        var file = Step.CONTROL.evidence(base, ID);
        var report = control();
        JsonSupport.writeJson(file, report);
        assertEquals("expected-failure", evidence.read(base, Step.CONTROL, 1, 1, true).status());
        assertEquals("inconclusive", evidence.read(base, Step.CONTROL, 1, 2, true).status());
        assertEquals("inconclusive", evidence.read(base, Step.CONTROL, 1, 1, false).status());

        var wrong = (ObjectNode) report.at("/variants/wrong-content-type");
        wrong.put("recoveryPassed", false);
        JsonSupport.writeJson(file, report);
        assertEquals("fail", evidence.read(base, Step.CONTROL, 1, 1, true).status());
        wrong.put("recoveryPassed", true);
        ((ObjectNode) report.at("/channels/c0")).put("hits", 1);
        JsonSupport.writeJson(file, report);
        assertEquals("fail", evidence.read(base, Step.CONTROL, 1, 1, true).status());

        report.put("releaseVersion", "1.0.1").put("contractVersion", "1.0.1");
        JsonSupport.writeJson(file, report);
        assertThrows(IllegalStateException.class, () -> evidence.read(base, Step.CONTROL, 1, 1, true));
    }

    private ObjectNode control() {
        String digest = "a".repeat(64);
        var report = JsonSupport.MAPPER.createObjectNode()
                .put("runId", Step.CONTROL.run(ID)).put("scenarioId", MediaTypeOracle.SCENARIO)
                .put("sourceCommit", evidence.report().sourceCommit()).put("dirty", evidence.report().dirty())
                .put("pomSha256", digest).put("releaseVersion", "1.0.0").put("releaseSha256", digest)
                .put("parameterSetId", ExperimentConfig.PARAMETER_SET_ID).put("contractVersion", "1.0.0")
                .put("contractSha256", digest).put("validator", "kappa-2.1.1").put("status", "fail");
        var channels = report.putObject("channels");
        for (int i = 0; i < 10; i++) channels.putObject("c" + i).put("sha256", digest).put("hits", 0);
        var variants = report.putObject("variants");
        for (String id : Step.CONTROL.variants) {
            boolean ok = id.equals("unacceptable-accept");
            variants.putObject(id).put("status", ok ? "pass" : "fail")
                    .put("expectedStatus", ok ? 406 : 415).put("httpStatus", ok ? 406 : 415)
                    .put("documented", ok).put("problemMatches", true).put("providerPassed", ok)
                    .put("consumerPassed", ok).put("deniedBeforeRead", true).put("recoveryPassed", true)
                    .putArray("dependencyMillis");
        }
        return report;
    }

    private static Result successful(Step step) {
        var statuses = new TreeMap<String, String>();
        for (String variant : step.variants) statuses.put(variant, "pass");
        int exit = step == Step.CONTROL ? 1 : 0;
        if (step == Step.CONTROL) statuses.put("wrong-content-type", "fail");
        return new Result(step.run(ID), step.scenario, step.release.version(), exit, exit, statuses,
                10, 0, "a".repeat(64), true, step == Step.CONTROL ? "expected-failure" : "pass");
    }
}
