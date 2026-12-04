package se.skltpnext.experiment001.evidence;

import com.fasterxml.jackson.databind.JsonNode;
import se.skltpnext.experiment001.scenario.ClientAssertionStimulus;
import se.skltpnext.experiment001.scenario.ScenarioEngine;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;

/** Captures the AUTHN execution's declared channels; raw data stays private until scanned. */
public final class ClientAssertionExecutionCapture {
    private static final List<String> EVENTS = List.of(
            "telemetry/spans.jsonl", "telemetry/decisions.jsonl", "telemetry/dependencies.jsonl",
            "telemetry/metadata.jsonl", "telemetry/discovery.jsonl", "telemetry/transitions.jsonl",
            "telemetry/observations.jsonl", "telemetry/authn-validation.jsonl", "audit/records.jsonl",
            "audit/observations.jsonl", "contract/validations.jsonl", "network/payload-call-ledger.jsonl",
            "errors/external.jsonl", "errors/harness.jsonl", "errors/http-response.txt", "phase-4/observations.jsonl",
            "results/source.json", "stimulus-result.json");
    private final Path root;
    private final String run;
    public ClientAssertionExecutionCapture(Path root, String run) { this.root = root; this.run = run; }

    public String capture(String variant, Path destination) throws Exception {
        synchronized (ClientAssertionExecutionCapture.class) {
            return captureExclusive(variant, destination);
        }
    }

    private String captureExclusive(String variant, Path destination) throws Exception {
        if (Files.exists(destination)) throw new IllegalStateException("Evidence destination already exists");
        Path console = root.resolve("console.log");
        if (!Files.isRegularFile(console)) throw new IllegalStateException("Server console capture required");
        Map<String, byte[]> before = readEvents();
        byte[] consoleBefore = Files.readAllBytes(console);
        var output = new ByteArrayOutputStream();
        var originalOut = System.out;
        var originalErr = System.err;
        ClientAssertionStimulus.Observation observation;
        try (var stream = new PrintStream(output, true, StandardCharsets.UTF_8)) {
            System.setOut(stream);
            System.setErr(stream);
            try {
                observation = new ClientAssertionStimulus(root, run).run(variant);
                new ScenarioEngine(root, run).reset(); // Drain server handlers before closing channels.
            } finally {
                System.out.flush(); System.err.flush();
                System.setOut(originalOut); System.setErr(originalErr);
            }
        }
        Map<String, byte[]> after = readEvents();
        if (!after.keySet().containsAll(before.keySet())) throw new IllegalStateException("Event channel disappeared");
        Map<String, byte[]> channels = new TreeMap<>();
        for (String name : EVENTS) {
            byte[] old = before.getOrDefault(name, new byte[0]);
            byte[] current = after.getOrDefault(name, new byte[0]);
            channels.put("events/" + name, delta(old, current));
        }
        channels.put("console/server.log", delta(consoleBefore, Files.readAllBytes(console)));
        channels.put("console/runner.log", output.toByteArray());
        channels.put("http/negative.txt", Files.readAllBytes(root.resolve("private/authn-responses")
                .resolve(observation.requestRef() + ".txt")));
        JsonNode node = JsonSupport.MAPPER.valueToTree(observation);
        JsonSupport.validateResource("experiment-001/schemas/authn-stimulus-observation.schema.json", node, "AUTHN observation");
        channels.put("observation.json", JsonSupport.MAPPER.writeValueAsBytes(node));

        Path privateDir = root.resolve("private/authn-capture").resolve("CAPTURE-" + UUID.randomUUID());
        Path registry = root.resolve("private/canaries.jsonl");
        List<Map<String, Object>> manifest = new ArrayList<>();
        boolean leaked = false;
        int index = 0;
        for (var entry : channels.entrySet()) {
            var capture = ClientAssertionChannelCapture.capture(entry.getValue(), privateDir.resolve(Integer.toString(++index)),
                    registry, destination.resolve(entry.getKey()));
            leaked |= !capture.exported();
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("channel", entry.getKey()); row.put("stage", index);
            row.put("sha256", capture.sha256()); row.put("hitCount", capture.hitCount());
            row.put("exported", capture.exported()); row.put("findings", capture.findings());
            manifest.add(row);
        }
        String status = leaked ? "fail" : ClientAssertionOracle.evaluate(
                JsonSupport.MAPPER.readTree(destination.resolve("observation.json").toFile()),
                rows(destination.resolve("events/telemetry/authn-validation.jsonl")),
                rows(destination.resolve("events/telemetry/decisions.jsonl")),
                Files.readAllBytes(destination.resolve("http/negative.txt")), run);
        var summary = Map.of("runId", run, "variant", variant, "privateCapture", privateDir.getFileName().toString(),
                "status", status, "channels", manifest);
        JsonSupport.validateResource("experiment-001/schemas/authn-capture.schema.json",
                JsonSupport.MAPPER.valueToTree(summary), "AUTHN capture");
        JsonSupport.writeJson(destination.resolve("capture.json"), summary);
        return status;
    }

    /** Re-checks exported and quarantined bytes and recomputes the oracle, never trusts status alone. */
    public String validate(Path destination, String expectedVariant) {
        try {
            if (Files.isSymbolicLink(destination)) return "inconclusive";
            JsonNode manifest = JsonSupport.MAPPER.readTree(destination.resolve("capture.json").toFile());
            JsonSupport.validateResource("experiment-001/schemas/authn-capture.schema.json", manifest, "AUTHN capture");
            if (!run.equals(manifest.path("runId").asText()) || !expectedVariant.equals(manifest.path("variant").asText()))
                return "inconclusive";
            Path privateDir = root.resolve("private/authn-capture").resolve(manifest.required("privateCapture").asText());
            if (Files.isSymbolicLink(privateDir) || !Files.isDirectory(privateDir)) return "inconclusive";
            var required = new java.util.TreeSet<String>();
            for (String event : EVENTS) required.add("events/" + event);
            required.addAll(List.of("console/server.log", "console/runner.log", "http/negative.txt", "observation.json"));
            var seen = new java.util.HashSet<String>();
            var expectedFiles = new java.util.HashSet<String>();
            expectedFiles.add("capture.json");
            boolean leaked = false;
            int expectedStage = 0;
            for (var entry : manifest.required("channels")) {
                String name = entry.required("channel").asText();
                if (!required.contains(name) || !seen.add(name) || entry.required("stage").asInt() != ++expectedStage)
                    return "inconclusive";
                Path stage = privateDir.resolve(Integer.toString(expectedStage));
                Path registry = stage.resolveSibling(stage.getFileName() + ".registry");
                if (!Files.isRegularFile(stage) || !Files.isRegularFile(registry) || Files.isSymbolicLink(stage)
                        || Files.isSymbolicLink(registry)) return "inconclusive";
                ClientAssertionChannelCapture.requireCompleteRegistry(Files.readAllBytes(registry));
                if (!entry.required("sha256").asText().equals(JsonSupport.sha256(stage))) return "inconclusive";
                var findings = ObservationScanner.scan(stage, registry);
                long hits = ObservationScanner.hits(findings);
                if (hits != entry.required("hitCount").asLong()
                        || !entry.required("findings").equals(JsonSupport.MAPPER.readTree(JsonSupport.MAPPER.writeValueAsBytes(findings)))) return "inconclusive";
                Path exported = destination.resolve(name);
                if (hits > 0) {
                    if (entry.required("exported").asBoolean() || Files.exists(exported)) return "inconclusive";
                    leaked = true;
                } else {
                    expectedFiles.add(name);
                    if (!entry.required("exported").asBoolean() || !Files.isRegularFile(exported)
                            || Files.isSymbolicLink(exported) || !entry.required("sha256").asText().equals(JsonSupport.sha256(exported))
                            || ObservationScanner.hits(ObservationScanner.scan(exported, registry)) != 0) return "inconclusive";
                }
            }
            if (!seen.equals(required)) return "inconclusive";
            var actualFiles = new java.util.HashSet<String>();
            try (var paths = Files.walk(destination)) {
                for (Path path : paths.toList()) {
                    if (Files.isSymbolicLink(path)) return "inconclusive";
                    if (Files.isRegularFile(path)) actualFiles.add(destination.relativize(path).toString().replace('\\', '/'));
                }
            }
            if (!actualFiles.equals(expectedFiles)) return "inconclusive";
            String result;
            if (leaked) result = "fail";
            else {
                JsonNode observation = JsonSupport.MAPPER.readTree(destination.resolve("observation.json").toFile());
                if (!expectedVariant.equals(observation.path("variant").asText())) return "inconclusive";
                result = ClientAssertionOracle.evaluate(observation,
                        rows(destination.resolve("events/telemetry/authn-validation.jsonl")),
                        rows(destination.resolve("events/telemetry/decisions.jsonl")),
                        Files.readAllBytes(destination.resolve("http/negative.txt")), run);
            }
            return result.equals(manifest.path("status").asText()) ? result : "inconclusive";
        } catch (Exception e) { return "inconclusive"; }
    }

    private Map<String, byte[]> readEvents() throws Exception {
        Path events = root.resolve("events");
        Map<String, byte[]> files = new TreeMap<>();
        if (!Files.exists(events)) return files;
        try (var paths = Files.walk(events)) {
            for (Path path : paths.toList()) {
                if (Files.isSymbolicLink(path)) throw new IllegalStateException("Symbolic event path");
                if (!Files.isRegularFile(path)) continue;
                String name = events.relativize(path).toString().replace('\\', '/');
                if (!EVENTS.contains(name)) throw new IllegalStateException("Undeclared event channel");
                files.put(name, Files.readAllBytes(path));
            }
        }
        return files;
    }

    private static byte[] delta(byte[] before, byte[] after) {
        if (after.length < before.length || !Arrays.equals(before, Arrays.copyOf(after, before.length)))
            throw new IllegalStateException("Source channel was rewritten");
        return Arrays.copyOfRange(after, before.length, after.length);
    }

    private static List<JsonNode> rows(Path file) throws Exception {
        List<JsonNode> rows = new ArrayList<>();
        for (String line : Files.readAllLines(file)) if (!line.isBlank()) rows.add(JsonSupport.MAPPER.readTree(line));
        return rows;
    }
}
