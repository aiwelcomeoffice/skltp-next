package se.skltpnext.experiment001.cli;

import se.skltpnext.experiment001.ExperimentConfig;
import se.skltpnext.experiment001.release.ExperimentRelease;
import se.skltpnext.experiment001.authorization.CryptoMaterial;
import se.skltpnext.experiment001.authorization.TlsMaterial;
import se.skltpnext.experiment001.contract.ConformanceGates;
import se.skltpnext.experiment001.contract.ContractValidators;
import se.skltpnext.experiment001.evidence.EvidenceCollector;
import se.skltpnext.experiment001.evidence.JsonSupport;
import se.skltpnext.experiment001.evidence.ExtendedReadEvidence;
import se.skltpnext.experiment001.scenario.ExtendedReadStimulus;
import se.skltpnext.experiment001.scenario.TraceSeparationStimulus;
import se.skltpnext.experiment001.release.ReleaseValidator;
import se.skltpnext.experiment001.scenario.ScenarioEngine;

import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

public final class ExperimentCli {
    private ExperimentCli() {
    }

    public static void main(String[] args) {
        int exit;
        try {
            exit = execute(args);
        } catch (ExperimentConfig.MissingRetryConfigurationException e) {
            System.err.println("experiment-001: required JVM retry flags missing; see experiment README");
            exit = 2;
        } catch (IllegalArgumentException e) {
            System.err.println("experiment-001: invalid command or argument");
            exit = 64;
        } catch (Exception e) {
            System.err.println("experiment-001: command failed; inspect safe generated evidence");
            exit = 70;
        }
        System.exit(exit);
    }

    static int execute(String[] args) throws IOException, InterruptedException {
        if (args.length == 0) {
            throw new IllegalArgumentException("command required");
        }
        String command = args[0];
        Map<String, String> options = options(Arrays.copyOfRange(args, 1, args.length));
        if (command.equals("run-suite") && options.containsKey("class")) {
            require(options, "class", "extended");
            if (options.size() != 2) throw new IllegalArgumentException("Expected only --class and --run-id");
            return new ExtendedSuite(required(options, "run-id")).run();
        }
        if (java.util.Set.of("reset-test-state", "run-scenario", "run-suite", "run-authn-extended",
                "validate-authn-extended", "run-dpop-extended", "validate-dpop-extended",
                "run-trace-extended", "validate-trace-extended", "run-separation-extended", "validate-separation-extended",
                "collect-evidence", "validate-evidence").contains(command)) {
            String run = required(options, "run-id");
            if (ExperimentRelease.prepared(ExperimentConfig.runtimeRoot(run), run) != ExperimentRelease.CORE)
                throw new IllegalArgumentException("Only media scenarios are implemented for the new release");
        }
        return switch (command) {
            case "verify-prerequisites" -> verifyPrerequisites();
            case "prepare-fixtures" -> prepareFixtures(options);
            case "validate" -> validate(options);
            case "start-environment" -> startEnvironment(options);
            case "check-readiness" -> checkReadiness(options);
            case "reset-test-state" -> resetTestState(options);
            case "run-scenario" -> runScenario(options);
            case "run-suite" -> runImplementedSuite(options);
            case "run-authn-extended" -> runAuthnExtended(options);
            case "validate-authn-extended" -> validateAuthnExtended(options);
            case "run-dpop-extended" -> runDpopExtended(options);
            case "validate-dpop-extended" -> validateDpopExtended(options);
            case "run-media-extended", "validate-media-extended", "run-trace-extended", "validate-trace-extended",
                    "run-separation-extended", "validate-separation-extended" -> extendedRead(options, command);
            case "collect-evidence" -> collectEvidence(options);
            case "validate-evidence" -> validateEvidence(options);
            case "stop-environment" -> stopEnvironment(options);
            default -> throw new IllegalArgumentException("Unknown Experiment 001 command");
        };
    }

    private static int runImplementedSuite(Map<String, String> options) {
        String phase = required(options, "through-phase");
        if (!java.util.Set.of("3", "4", "5").contains(phase)) throw new IllegalArgumentException("Implemented suite phases: 3, 4, 5");
        String runId = required(options, "run-id");
        var engine = new ScenarioEngine(ExperimentConfig.runtimeRoot(runId), runId);
        if (!engine.ready()) throw new IllegalStateException("Environment not ready");
        java.util.ArrayList<String> variants = new java.util.ArrayList<>();
        variants.addAll(ExperimentConfig.PHASE_1_VARIANTS.stream().sorted().toList());
        variants.addAll(ExperimentConfig.PHASE_2_VARIANTS.stream().sorted().toList());
        variants.addAll(ExperimentConfig.PHASE_3_VARIANTS.stream().sorted().toList());
        if (Integer.parseInt(phase) >= 4) variants.addAll(ExperimentConfig.PHASE_4_VARIANTS.stream().sorted().toList());
        if (phase.equals("5")) variants.addAll(ExperimentConfig.PHASE_5_VARIANTS.stream().sorted().toList());
        boolean passed = true;
        for (String key : variants) {
            String[] parts = key.split("/", 2);
            var result = engine.run(parts[0], parts[1]);
            System.out.println(key + ": " + result.status());
            passed &= result.passed();
        }
        System.out.println("phase-1-through-" + phase + ": " + (passed ? "pass" : "inconclusive"));
        return passed ? 0 : 2;
    }

    /** Extended AUTHN evidence is separate from the established core evidence directory. */
    private static int runAuthnExtended(Map<String, String> options) {
        String runId = required(options, "run-id");
        Path runtime = ExperimentConfig.runtimeRoot(runId);
        if (!new ScenarioEngine(runtime, runId).ready()) throw new IllegalStateException("Environment not ready");
        var capture = new se.skltpnext.experiment001.evidence.ClientAssertionExecutionCapture(runtime, runId);
        Path evidence = ExperimentConfig.moduleRoot().resolve("target/experiment-001/authn-evidence").resolve(runId);
        if (Files.exists(evidence)) throw new IllegalStateException("AUTHN evidence destination exists");
        if (!se.skltpnext.experiment001.scenario.ClientAssertionStimulus.variants().equals(
                se.skltpnext.experiment001.evidence.ClientAssertionOracle.variants()))
            throw new IllegalStateException("AUTHN execution and independent oracle variants differ");
        var outcomes = new java.util.ArrayList<String>();
        for (String variant : se.skltpnext.experiment001.scenario.ClientAssertionStimulus.variants().stream().sorted().toList()) {
            Path destination = evidence.resolve(variant);
            final String result;
            try { result = capture.capture(variant, destination); }
            catch (Exception e) { throw new IllegalStateException("AUTHN capture failed", e); }
            String validated = capture.validate(destination, variant);
            String outcome = result.equals(validated) ? validated : "inconclusive";
            System.out.println("E001-AUTHN-001/" + variant + ": " + outcome);
            outcomes.add(outcome);
        }
        String status = authnAggregate(outcomes);
        System.out.println("authn-extended: " + status);
        return extendedExit(status);
    }

    private static int validateAuthnExtended(Map<String, String> options) {
        String runId = required(options, "run-id");
        Path runtime = ExperimentConfig.runtimeRoot(runId);
        var capture = new se.skltpnext.experiment001.evidence.ClientAssertionExecutionCapture(runtime, runId);
        Path evidence = ExperimentConfig.moduleRoot().resolve("target/experiment-001/authn-evidence").resolve(runId);
        var variants = se.skltpnext.experiment001.evidence.ClientAssertionOracle.variants();
        try (var paths = Files.list(evidence)) {
            var entries = paths.toList();
            if (Files.isSymbolicLink(evidence) || entries.stream().anyMatch(Files::isSymbolicLink)
                    || !entries.stream().map(p -> p.getFileName().toString()).collect(java.util.stream.Collectors.toSet()).equals(variants)) {
                System.out.println("authn-extended-validation: inconclusive"); return 2;
            }
        } catch (IOException e) {
            System.out.println("authn-extended-validation: inconclusive"); return 2;
        }
        var outcomes = new java.util.ArrayList<String>();
        for (String variant : variants.stream().sorted().toList()) {
            String result = capture.validate(evidence.resolve(variant), variant);
            System.out.println("E001-AUTHN-001/" + variant + ": " + result);
            outcomes.add(result);
        }
        String status = authnAggregate(outcomes);
        System.out.println("authn-extended-validation: " + status);
        return extendedExit(status);
    }

    /** Extended DPoP evidence is separate from the established core evidence directory. */
    private static int runDpopExtended(Map<String, String> options) throws IOException, InterruptedException {
        String runId = required(options, "run-id");
        Path runtime = ExperimentConfig.runtimeRoot(runId);
        var engine = new ScenarioEngine(runtime, runId);
        if (!engine.ready()) throw new IllegalStateException("Environment not ready");
        var capture = new se.skltpnext.experiment001.evidence.DpopExecutionCapture(runtime, runId);
        Path evidence = ExperimentConfig.moduleRoot().resolve("target/experiment-001/dpop-evidence").resolve(runId);
        if (Files.exists(evidence)) throw new IllegalStateException("DPoP evidence destination exists");
        if (!se.skltpnext.experiment001.scenario.DpopStimulus.variants().equals(
                se.skltpnext.experiment001.evidence.DpopOracle.variants()))
            throw new IllegalStateException("DPoP execution and independent oracle variants differ");
        Files.createDirectories(evidence.getParent());
        Files.createDirectory(evidence);
        var variants = se.skltpnext.experiment001.scenario.DpopStimulus.variants().stream().sorted().toList();
        return runDpopVariants(variants, variant -> {
            Path attempt = Files.createTempDirectory(runtime.resolve("private"), "dpop-attempt-").resolve("export");
            String result = capture.capture(variant, attempt);
            String validated = capture.validate(attempt, variant);
            Files.move(attempt, evidence.resolve(variant));
            return result.equals(validated) ? validated : "inconclusive";
        }, engine::reset);
    }

    static int runDpopVariants(List<String> variants, DpopVariantExecution execute, Runnable reset)
            throws InterruptedException {
        var outcomes = new java.util.ArrayList<String>();
        for (String variant : variants) {
            String outcome;
            boolean executionFailed = false;
            try {
                outcome = execute.run(variant);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw e;
            } catch (Exception e) {
                outcome = "inconclusive";
                executionFailed = true;
            }
            System.out.println("E001-DPOP-001/" + variant + ": " + outcome);
            outcomes.add(outcome);
            if (executionFailed) {
                try {
                    reset.run();
                } catch (RuntimeException e) {
                    System.out.println("dpop-extended: environment reset failed");
                    break;
                }
            }
        }
        String status = authnAggregate(outcomes);
        System.out.println("dpop-extended: " + status);
        return extendedExit(status);
    }

    @FunctionalInterface
    interface DpopVariantExecution {
        String run(String variant) throws Exception;
    }

    private static int validateDpopExtended(Map<String, String> options) {
        String runId = required(options, "run-id");
        Path runtime = ExperimentConfig.runtimeRoot(runId);
        var capture = new se.skltpnext.experiment001.evidence.DpopExecutionCapture(runtime, runId);
        Path evidence = ExperimentConfig.moduleRoot().resolve("target/experiment-001/dpop-evidence").resolve(runId);
        var variants = se.skltpnext.experiment001.evidence.DpopOracle.variants();
        try (var paths = Files.list(evidence)) {
            var entries = paths.toList();
            if (Files.isSymbolicLink(evidence) || entries.stream().anyMatch(Files::isSymbolicLink)
                    || !variants.containsAll(entries.stream().map(p -> p.getFileName().toString()).toList())) {
                System.out.println("dpop-extended-validation: inconclusive"); return 2;
            }
        } catch (IOException e) {
            System.out.println("dpop-extended-validation: inconclusive"); return 2;
        }
        var outcomes = new java.util.ArrayList<String>();
        for (String variant : variants.stream().sorted().toList()) {
            String result = capture.validate(evidence.resolve(variant), variant);
            System.out.println("E001-DPOP-001/" + variant + ": " + result);
            outcomes.add(result);
        }
        String status = authnAggregate(outcomes);
        System.out.println("dpop-extended-validation: " + status);
        return extendedExit(status);
    }

    private static int extendedRead(Map<String, String> options, String command) {
        boolean execute = command.startsWith("run-");
        String run = required(options, "run-id");
        Path root = ExperimentConfig.runtimeRoot(run);
        var evidence = switch (command) {
            case "run-separation-extended", "validate-separation-extended" ->
                    ExtendedReadEvidence.separation(root, run, required(options, "source-run-id"));
            case "run-trace-extended", "validate-trace-extended" -> ExtendedReadEvidence.trace(root, run);
            default -> ExtendedReadEvidence.media(root, run);
        };
        Path file = ExperimentConfig.moduleRoot().resolve("target/experiment-001")
                .resolve(evidence.name() + "-evidence").resolve(run + ".json");
        if (execute) {
            var engine = new ScenarioEngine(root, run);
            if (!engine.ready() || Files.exists(file) || Files.exists(evidence.observations()))
                throw new IllegalStateException("Fresh extended read run required");
            java.util.function.Consumer<String> stimulus = evidence.name().equals("separation")
                    ? new TraceSeparationStimulus(root, run, required(options, "source-run-id"))::runVariant
                    : new ExtendedReadStimulus(root, run, evidence.scenario())::runVariant;
            for (String variant : evidence.variantIds()) {
                try {
                    stimulus.accept(variant);
                } catch (RuntimeException failure) {
                    System.out.println(evidence.scenario() + "/" + variant + ": execution incomplete");
                    engine.reset();
                }
            }
            try {
                evidence.capture(file);
            } catch (Exception incomplete) {
                System.out.println(evidence.name() + "-extended: inconclusive");
                return 2;
            }
        }
        var report = evidence.validate(file);
        if (report != null) report.variants().forEach((variant, result) ->
                System.out.println(report.scenarioId() + "/" + variant + ": " + result.status()
                        + " " + result.details()));
        String status = report == null ? "inconclusive" : report.status();
        System.out.println(evidence.name() + (execute ? "-extended: " : "-extended-validation: ") + status);
        return extendedExit(status);
    }

    private static String authnAggregate(List<String> outcomes) {
        if (outcomes.contains("fail")) return "fail";
        return outcomes.stream().allMatch("pass"::equals) ? "pass" : "inconclusive";
    }
    private static int extendedExit(String status) {
        return "pass".equals(status) ? 0 : "fail".equals(status) ? 1 : 2;
    }

    private static int verifyPrerequisites() {
        boolean java = "25.0.5.1+2-LTS".equals(System.getProperty("java.runtime.version"))
                && System.getProperty("java.vendor", "").contains("Eclipse Adoptium");
        boolean linuxAmd64 = "Linux".equals(System.getProperty("os.name"))
                && "amd64".equals(System.getProperty("os.arch"));
        boolean wrapper = readText(Path.of(".mvn/wrapper/maven-wrapper.properties"))
                .contains("apache-maven-3.10.3-bin.zip")
                && readText(Path.of(".mvn/wrapper/maven-wrapper.properties"))
                .contains("wrapperVersion=3.3.4");
        boolean noSourcePrivate = noSourcePrivateMaterial();
        boolean noRetry = ExperimentConfig.noRetryProcessConfigured();
        boolean loopback = loopbackAvailable();
        boolean pass = java && linuxAmd64 && wrapper && noSourcePrivate && noRetry && loopback;
        System.out.println("prerequisite-checks: runtime=" + outcome(java)
                + ", platform=" + outcome(linuxAmd64)
                + ", wrapper=" + outcome(wrapper)
                + ", source-private-scan=" + outcome(noSourcePrivate)
                + ", one-attempt-jvm=" + outcome(noRetry)
                + ", loopback=" + outcome(loopback));
        System.out.println(pass ? "prerequisites: pass" : "prerequisites: inconclusive");
        return pass ? 0 : 2;
    }

    private static int prepareFixtures(Map<String, String> options) {
        var release = ExperimentRelease.select(required(options, "release"));
        new ReleaseValidator().validate(release);
        require(options, "parameters", "1.0.0");
        String runId = required(options, "run-id");
        Path runtime = ExperimentConfig.runtimeRoot(runId);
        if (Files.exists(runtime)) {
            RuntimeEnvironment.EnvironmentInfo existing = safeEnvironment(runtime);
            if (existing != null && ProcessHandle.of(existing.pid()).map(ProcessHandle::isAlive).orElse(false)) {
                throw new IllegalStateException("Run is active");
            }
            try {
                EvidenceCollector.deleteTree(runtime);
            } catch (IOException e) {
                throw new IllegalStateException("Cannot reset generated runtime state", e);
            }
        }
        writeFixtures(runtime, runId, release);
        return 0;
    }

    static void writeFixtures(Path runtime, String runId, ExperimentRelease release) {
        CryptoMaterial material = CryptoMaterial.generate(runtime);
        TlsMaterial.generate(runtime);
        JsonSupport.writeJson(runtime.resolve("runtime-fixture.json"), Map.of(
                "runId", runId,
                "releaseVersion", release.version(),
                "parameterVersion", "1.0.0",
                "status", "prepared",
                "privateState", "target-only",
                "publicJwkFingerprints", material.publicFingerprints()));
        System.out.println("fixtures: prepared");
    }

    private static int validate(Map<String, String> options) {
        String runId = required(options, "run-id");
        Path runtime = ExperimentConfig.runtimeRoot(runId);
        if (!Files.isDirectory(runtime.resolve("private"))) {
            throw new IllegalStateException("Fixtures are not prepared");
        }
        var release = ExperimentRelease.prepared(runtime, runId);
        new ReleaseValidator().validate(release);
        System.out.println("release-validation: pass " + release.version());
        try {
            new ContractValidators(release).validateStructure();
        } catch (IllegalArgumentException e) {
            System.out.println("contract-structure: inconclusive (" + safeDiagnostic(e.getMessage()) + ")");
            return 2;
        }
        System.out.println("contract-structure: pass");
        ConformanceGates.GateReport gates = new ConformanceGates().run(release);
        JsonSupport.writeJson(runtime.resolve("validation/tool-gates.json"), gates);
        System.out.println("tool-gates: " + gates.status());
        return gates.passed() ? 0 : 2;
    }

    private static int startEnvironment(Map<String, String> options) {
        String runId = required(options, "run-id");
        Path runtime = ExperimentConfig.runtimeRoot(runId);
        if (!Files.isDirectory(runtime.resolve("private"))) {
            throw new IllegalStateException("Fixtures are not prepared");
        }
        new ReleaseValidator().validate(ExperimentRelease.prepared(runtime, runId));
        System.out.println("environment: starting");
        new RuntimeEnvironment(runtime, runId).serve();
        return 0;
    }

    private static int checkReadiness(Map<String, String> options) {
        String runId = required(options, "run-id");
        boolean ready = new ScenarioEngine(ExperimentConfig.runtimeRoot(runId), runId).ready();
        System.out.println(ready ? "readiness: pass" : "readiness: not-ready");
        return ready ? 0 : 2;
    }

    private static int resetTestState(Map<String, String> options) {
        String runId = required(options, "run-id");
        String scenario = required(options, "scenario");
        String variant = required(options, "variant");
        if (!ExperimentConfig.IMPLEMENTED_VARIANTS.contains(scenario + "/" + variant)) {
            throw new IllegalArgumentException("Scenario/variant is not implemented");
        }
        new ScenarioEngine(ExperimentConfig.runtimeRoot(runId), runId)
                .resetForScenario(scenario, variant);
        System.out.println("state-reset: pass");
        return 0;
    }

    private static int runScenario(Map<String, String> options) {
        String runId = required(options, "run-id");
        var result = new ScenarioEngine(ExperimentConfig.runtimeRoot(runId), runId)
                .run(required(options, "scenario"), required(options, "variant"));
        System.out.println(result.scenarioId() + "/" + result.variantId() + ": " + result.status());
        return result.passed() ? 0 : 2;
    }

    private static int collectEvidence(Map<String, String> options) {
        String runId = required(options, "run-id");
        var result = new EvidenceCollector(ExperimentConfig.runtimeRoot(runId),
                ExperimentConfig.evidenceRoot(runId), runId).collect();
        System.out.println("evidence: " + result.status());
        return "pass".equals(result.status()) ? 0 : 2;
    }

    private static int validateEvidence(Map<String, String> options) {
        String runId = required(options, "run-id");
        var result = new EvidenceCollector(ExperimentConfig.runtimeRoot(runId),
                ExperimentConfig.evidenceRoot(runId), runId).validate();
        System.out.println("evidence-validation: " + result.status());
        return result.passed() ? 0 : 2;
    }

    private static int stopEnvironment(Map<String, String> options) {
        String runId = required(options, "run-id");
        Path runtime = ExperimentConfig.runtimeRoot(runId);
        RuntimeEnvironment.EnvironmentInfo environment = safeEnvironment(runtime);
        if (environment != null) {
            ProcessHandle.of(environment.pid()).filter(ProcessHandle::isAlive).ifPresent(handle -> {
                String command = handle.info().commandLine().orElse("");
                if (!command.contains("experiment-001-cli.jar")) {
                    throw new IllegalStateException("PID does not match the experiment CLI");
                }
                handle.destroy();
                try {
                    handle.onExit().get(5, TimeUnit.SECONDS);
                } catch (Exception e) {
                    handle.destroyForcibly();
                }
            });
        }
        removePrivate(runtime);
        System.out.println("environment: stopped; private state removed");
        return 0;
    }

    static void removePrivate(Path runtime) {
        Path privateDir = runtime.resolve("private");
        if (Files.exists(privateDir)) {
            try {
                EvidenceCollector.deleteTree(privateDir);
            } catch (IOException e) {
                throw new IllegalStateException("Cannot remove private generated state", e);
            }
        }
    }

    private static RuntimeEnvironment.EnvironmentInfo safeEnvironment(Path runtime) {
        try {
            return Files.isRegularFile(runtime.resolve("environment.json"))
                    ? RuntimeEnvironment.read(runtime) : null;
        } catch (Exception ignored) {
            return null;
        }
    }

    private static Map<String, String> options(String[] args) {
        if (args.length % 2 != 0) {
            throw new IllegalArgumentException("Options must be --name value pairs");
        }
        Map<String, String> result = new LinkedHashMap<>();
        for (int i = 0; i < args.length; i += 2) {
            if (!args[i].startsWith("--") || result.put(args[i].substring(2), args[i + 1]) != null) {
                throw new IllegalArgumentException("Invalid or duplicate option");
            }
        }
        return result;
    }

    private static String required(Map<String, String> options, String name) {
        String value = options.get(name);
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("Missing --" + name);
        }
        return value;
    }

    private static void require(Map<String, String> options, String name, String expected) {
        if (!expected.equals(required(options, name))) {
            throw new IllegalArgumentException("Unsupported " + name);
        }
    }

    private static boolean noSourcePrivateMaterial() {
        try (var stream = Files.walk(Path.of("src"))) {
            return stream.filter(Files::isRegularFile).noneMatch(path ->
                    path.getFileName().toString().matches("(?i).*(\\.p12|\\.jks|private.*\\.jwk|passwords).*"));
        } catch (IOException e) {
            return false;
        }
    }

    private static boolean loopbackAvailable() {
        try (ServerSocket socket = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))) {
            return socket.isBound();
        } catch (IOException e) {
            return false;
        }
    }

    private static String readText(Path path) {
        try {
            return Files.readString(path);
        } catch (IOException e) {
            return "";
        }
    }

    private static String outcome(boolean value) {
        return value ? "pass" : "fail";
    }

    private static String safeDiagnostic(String value) {
        if (value == null) {
            return "validator-error";
        }
        String sanitized = value.replaceAll("[^a-zA-Z0-9 .:_,-]", "?");
        return sanitized.substring(0, Math.min(160, sanitized.length()));
    }
}
