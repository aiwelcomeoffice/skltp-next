package se.skltpnext.experiment001.cli;

import se.skltpnext.experiment001.ExperimentConfig;
import se.skltpnext.experiment001.evidence.ExtendedSuiteEvidence;
import se.skltpnext.experiment001.evidence.ExtendedSuiteEvidence.Result;
import se.skltpnext.experiment001.evidence.ExtendedSuiteEvidence.Step;
import se.skltpnext.experiment001.evidence.JsonSupport;
import se.skltpnext.experiment001.release.ExperimentRelease;
import se.skltpnext.experiment001.release.ReleaseValidator;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static java.nio.file.LinkOption.NOFOLLOW_LINKS;
import static java.nio.file.StandardCopyOption.ATOMIC_MOVE;

/** One runner, a fresh server process and a separate fixture tree for each step. */
final class ExtendedSuite {
    private final String suite;
    private final Path base = ExperimentConfig.moduleRoot().resolve("target/experiment-001");
    private final Path output;
    private final ExtendedSuiteEvidence evidence;
    private volatile boolean stopping;

    ExtendedSuite(String suite) {
        ExperimentConfig.validateRunId(suite);
        if (suite.equals(".") || suite.equals("..")) throw new IllegalArgumentException("Invalid suite id");
        for (Step step : Step.values()) ExperimentConfig.validateRunId(step.run(suite));
        this.suite = suite;
        output = base.resolve("extended-evidence").resolve(suite);
        evidence = new ExtendedSuiteEvidence(suite);
    }

    int run() throws IOException, InterruptedException {
        if (ExperimentCli.execute(new String[]{"verify-prerequisites"}) != 0) return 2;
        for (Step step : Step.values()) {
            if (!Files.notExists(ExperimentConfig.runtimeRoot(step.run(suite)), NOFOLLOW_LINKS)
                    || !Files.notExists(step.evidence(base, suite), NOFOLLOW_LINKS))
                throw new IllegalStateException("Fresh suite id required");
        }
        Files.createDirectories(output.getParent());
        Files.createDirectory(output);
        checkpoint();
        // Let the owner finish its current operation and cleanup even on SIGINT/SIGTERM.
        var done = new CountDownLatch(1);
        var hook = new Thread(() -> {
            stopping = true;
            try { done.await(); }
            catch (InterruptedException e) { Thread.currentThread().interrupt(); }
        }, "extended-cleanup");
        Runtime.getRuntime().addShutdownHook(hook);
        try {
            boolean traceReady = false;
            for (Step step : Step.values()) {
                if (stopping) return 2;
                Result result = step == Step.SEPARATION && !traceReady
                        ? incomplete(step, -1, -1) : execute(step);
                if (stopping && step == Step.CONTROL) return 2;
                evidence.add(step, result);
                checkpoint();
                System.out.println(result.runId() + ": " + result.status());
                if (step == Step.TRACE) traceReady = result.status().equals("pass");
                if (!result.privateRemoved()) return 2;
            }
            var report = evidence.report();
            System.out.println("extended: " + report.status() + " (" + report.passedVariants() + "/35)");
            return switch (report.status()) {
                case "pass" -> 0;
                case "fail" -> 1;
                default -> 2;
            };
        } finally {
            done.countDown();
            try { Runtime.getRuntime().removeShutdownHook(hook); }
            catch (IllegalStateException shuttingDown) { /* The hook is already waiting. */ }
        }
    }

    private Result execute(Step step) throws IOException, InterruptedException {
        String run = step.run(suite);
        Path runtime = ExperimentConfig.runtimeRoot(run);
        Files.createDirectories(runtime.getParent());
        Files.createDirectory(runtime);
        Process server = null;
        int runExit = -1;
        int validationExit = -1;
        try {
            new ReleaseValidator().validate(step.release);
            ExperimentCli.writeFixtures(runtime, run, step.release);
            if (stopping || ExperimentCli.execute(new String[]{"validate", "--run-id", run}) != 0 || stopping)
                throw new IllegalStateException("Fixture validation failed");
            server = start(run, runtime);
            awaitReady(server, run, runtime, step.release);
            try {
                runExit = command("run", step);
            } catch (RuntimeException | IOException failure) {
                System.out.println(run + ": incomplete execution");
            }
            validationExit = command("validate", step);
        } catch (RuntimeException | IOException failure) {
            System.out.println(run + ": incomplete lifecycle");
        } finally {
            try {
                if (server != null) {
                    server.destroy();
                    if (!server.waitFor(5, TimeUnit.SECONDS)) server.destroyForcibly().waitFor();
                }
            } catch (InterruptedException interrupted) {
                server.destroyForcibly().waitFor();
                throw interrupted;
            } finally {
                ExperimentCli.removePrivate(runtime);
            }
        }
        try {
            return evidence.read(base, step, runExit, validationExit, Files.notExists(runtime.resolve("private"), NOFOLLOW_LINKS));
        } catch (RuntimeException | IOException invalid) {
            return incomplete(step, runExit, validationExit);
        }
    }

    private Result incomplete(Step step, int runExit, int validationExit) {
        String run = step.run(suite);
        boolean removed = Files.notExists(ExperimentConfig.runtimeRoot(run).resolve("private"), NOFOLLOW_LINKS);
        return new Result(run, step.scenario, step.release.version(), runExit, validationExit, Map.of(),
                0, 0, null, removed, "inconclusive");
    }

    private int command(String action, Step step) throws IOException, InterruptedException {
        String command = action + "-" + step.command + "-extended";
        String run = step.run(suite);
        return ExperimentCli.execute(step == Step.SEPARATION
                ? new String[]{command, "--run-id", run, "--source-run-id", Step.TRACE.run(suite)}
                : new String[]{command, "--run-id", run});
    }

    private static Process start(String run, Path runtime) throws IOException {
        return new ProcessBuilder(Path.of(System.getProperty("java.home"), "bin/java").toString(),
                "-Djdk.httpclient.redirects.retrylimit=1", "-Djdk.httpclient.disableRetryConnect=true",
                "-Djdk.httpclient.enableAllMethodRetry=false", "-jar", "target/experiment-001-cli.jar",
                "start-environment", "--run-id", run)
                .redirectErrorStream(true).redirectOutput(runtime.resolve("console.log").toFile()).start();
    }

    private void awaitReady(Process server, String run, Path runtime, ExperimentRelease release)
            throws IOException, InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(30);
        while (!stopping && server.isAlive() && System.nanoTime() < deadline) {
            if (Files.isRegularFile(runtime.resolve("environment.json"))) {
                try {
                    var env = RuntimeEnvironment.read(runtime);
                    if (env.pid() == server.pid() && run.equals(env.runId())
                            && ExperimentRelease.prepared(runtime, run) == release
                            && ExperimentCli.execute(new String[]{"check-readiness", "--run-id", run}) == 0) return;
                } catch (IllegalStateException | IllegalArgumentException pending) {
                    // environment.json can still be in the process of being written.
                }
            }
            Thread.sleep(100);
        }
        throw new IllegalStateException("Server did not become ready");
    }

    private void checkpoint() throws IOException {
        Path stage = output.resolve("pending.json");
        JsonSupport.writeJson(stage, evidence.report());
        Files.move(stage, output.resolve("report.json"), ATOMIC_MOVE);
    }
}
