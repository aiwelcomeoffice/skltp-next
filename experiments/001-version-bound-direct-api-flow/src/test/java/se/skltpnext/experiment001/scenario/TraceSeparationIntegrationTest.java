package se.skltpnext.experiment001.scenario;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;
import se.skltpnext.experiment001.authorization.CryptoMaterial;
import se.skltpnext.experiment001.authorization.TlsMaterial;
import se.skltpnext.experiment001.cli.RuntimeEnvironment;
import se.skltpnext.experiment001.evidence.CompletedTrace;
import se.skltpnext.experiment001.evidence.ExtendedReadEvidence;
import se.skltpnext.experiment001.evidence.JsonSupport;
import se.skltpnext.experiment001.evidence.TraceBoundaryOracle;
import se.skltpnext.experiment001.evidence.TraceSeparationOracle;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class TraceSeparationIntegrationTest {
    @TempDir Path temp;

    private Path prepare(String run) throws Exception {
        Path root = temp.resolve("runtime").resolve(run);
        CryptoMaterial.generate(root);
        TlsMaterial.generate(root);
        Files.createFile(root.resolve("console.log"));
        JsonSupport.writeJson(root.resolve("runtime-fixture.json"), Map.of("runId", run,
                "releaseVersion", "1.0.0", "parameterVersion", "1.0.0"));
        return root;
    }

    @Test @Timeout(120)
    void requiresCompletedSourceAndFreshDecisionsForEachRead() throws Exception {
        Path prior = prepare("prior");
        Path root = prepare("current");
        var runner = new TraceSeparationStimulus(root, "current", "prior");
        String reused = "reused-known-trace-id";
        String forged = "forged-valid-trace-id";
        assertThrows(IllegalArgumentException.class, () -> CompletedTrace.load(root, "current", "current"));
        assertThrows(IllegalArgumentException.class, () -> CompletedTrace.load(root, "current", ".."));
        try (var _ = new RuntimeEnvironment(prior, "prior").start()) {
            var initial = new ExtendedReadStimulus(prior, "prior", TraceBoundaryOracle.SCENARIO);
            TraceBoundaryOracle.VARIANTS.forEach(initial::runVariant);
            var evidence = ExtendedReadEvidence.trace(prior, "prior");
            Path report = temp.resolve("trace-evidence/prior.json");
            evidence.capture(report);
            assertEquals("pass", evidence.validate(report).status());
            assertThrows(IllegalStateException.class, () -> runner.runVariant(reused));
        }
        // JUnit owns the temporary files. Remove private state from the closed fixture.
        Files.move(prior.resolve("private"), temp.resolve("retired-private"));
        var source = CompletedTrace.load(root, "current", "prior");
        try (var _ = new RuntimeEnvironment(root, "current").start()) {
            TraceSeparationOracle.VARIANTS.forEach(runner::runVariant);
            var evidence = ExtendedReadEvidence.separation(root, "current", "prior");
            var oracle = new TraceSeparationOracle(root, "current", "prior");
            Path report = temp.resolve("report.json");
            evidence.capture(report);
            var result = evidence.validate(report);
            assertNotNull(result);
            assertEquals("pass", result.status(), () -> result.variants().toString());
            assertTrue(result.channels().values().stream().allMatch(c -> c.hits() == 0));
            var known = result.variants().get(reused);
            var fresh = result.variants().get(forged);
            assertEquals(source.traceId(), known.traceRef());
            assertFalse(source.traceIds().contains(fresh.traceRef()));
            var refs = new HashSet<>(source.auditIds());
            for (var entry : result.variants().values()) {
                assertTrue(entry.distinctReferences());
                assertEquals(List.of(200, 200, 403), entry.calls().stream().map(TraceSeparationOracle.Call::httpStatus).toList());
                assertEquals(List.of("allow", "allow", "deny"),
                        entry.calls().stream().map(TraceSeparationOracle.Call::policyResult).toList());
                for (var call : entry.calls()) {
                    assertTrue(call.passed());
                    assertTrue(refs.add(call.auditRef()));
                    assertTrue(refs.add(call.decisionRef()));
                }
            }

            Path audits = root.resolve("events/audit/records.jsonl");
            String records = Files.readString(audits);
            String first = known.calls().getFirst().auditRef();
            Files.writeString(audits, records.replace(first, fresh.calls().getFirst().auditRef()));
            assertEquals("fail", oracle.evaluate(reused).status());
            assertNull(evidence.validate(report));
            Files.writeString(audits, records.replace(first, source.auditIds().iterator().next()));
            assertFalse(oracle.evaluate(reused).distinctReferences());
            String disguised = fresh.traceRef().replaceFirst("(.{8})(.{4})(.{4})(.{4})(.{12})", "AUDIT-$1-$2-$3-$4-$5");
            Files.writeString(audits, records.replace(first, disguised));
            assertFalse(oracle.evaluate(forged).distinctReferences());
            Files.writeString(audits, records);

            Path decisions = root.resolve("events/telemetry/decisions.jsonl");
            String original = Files.readString(decisions);
            Files.writeString(decisions, original.replace(known.calls().getLast().decisionRef(),
                    known.calls().getFirst().decisionRef()));
            assertEquals("fail", oracle.evaluate(reused).status());
            Files.writeString(decisions, original.replace("phase-2-local-deny-1.0.0", "1.0.0"));
            assertFalse(oracle.evaluate(forged).calls().getLast().passed());
            Files.writeString(decisions, original);

            Path client = evidence.observations();
            String inputs = Files.readString(client);
            Files.writeString(client, inputs.replace("\"resourceMatches\":true", "\"resourceMatches\":false"));
            assertEquals("fail", oracle.evaluate(reused).status());
            Files.writeString(client, inputs.replace(fresh.traceRef(), known.traceRef()));
            assertEquals("fail", oracle.evaluate(forged).status());
            Files.writeString(client, inputs);
            assertEquals(result, evidence.validate(report));

            Path originalSpans = prior.resolve("events/telemetry/spans.jsonl");
            Files.writeString(originalSpans, Files.readString(originalSpans).replace(source.traceId(), fresh.traceRef()));
            assertEquals("inconclusive", oracle.evaluate(reused).status());
            assertNull(evidence.validate(report));
        }
    }
}
