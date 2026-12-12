package se.skltpnext.experiment001.evidence;

import com.fasterxml.jackson.databind.JsonNode;
import com.nimbusds.jose.jwk.ECKey;
import se.skltpnext.experiment001.scenario.DpopStimulus;
import se.skltpnext.experiment001.scenario.ScenarioEngine;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;

/** Captures the DPoP execution's declared channels; raw data stays private until scanned. */
public final class DpopExecutionCapture {
    private static final List<String> EVENTS = List.of(
            "telemetry/spans.jsonl", "telemetry/decisions.jsonl", "telemetry/dependencies.jsonl",
            "telemetry/metadata.jsonl", "telemetry/discovery.jsonl", "telemetry/transitions.jsonl",
            "telemetry/observations.jsonl", "telemetry/authn-validation.jsonl", "audit/records.jsonl",
            "audit/observations.jsonl", "contract/validations.jsonl", "network/payload-call-ledger.jsonl",
            "errors/external.jsonl", "errors/harness.jsonl", "errors/http-response.txt", "phase-4/observations.jsonl",
            "results/source.json", "stimulus-result.json");
    private final Path root;
    private final String run;
    public DpopExecutionCapture(Path root, String run) { this.root = root; this.run = run; }

    public String capture(String variant, Path destination) throws Exception {
        synchronized (DpopExecutionCapture.class) {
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
        DpopStimulus.Observation observation;
        try (var stream = new PrintStream(output, true, StandardCharsets.UTF_8)) {
            System.setOut(stream);
            System.setErr(stream);
            try {
                observation = new DpopStimulus(root, run).run(variant);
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
        byte[] rawResponse = Files.readAllBytes(root.resolve("private/dpop-responses")
                .resolve(observation.requestRef() + ".txt"));
        // Missing proof intentionally issues a bearer control token. Never export those bytes.
        channels.put("http/negative.txt", variant.equals("token-missing")
                ? "private bearer response; see safe observation\n".getBytes(StandardCharsets.UTF_8) : rawResponse);
        JsonNode node = JsonSupport.MAPPER.valueToTree(observation);
        JsonSupport.validateResource("experiment-001/schemas/dpop-stimulus-observation.schema.json", node, "DPoP observation");
        channels.put("observation.json", JsonSupport.MAPPER.writeValueAsBytes(node));

        Path privateDir = root.resolve("private/dpop-capture").resolve("CAPTURE-" + UUID.randomUUID());
        Files.createDirectories(privateDir);
        Files.write(privateDir.resolve("response"), rawResponse, java.nio.file.StandardOpenOption.CREATE_NEW);
        String privateResponseSha256 = JsonSupport.sha256(rawResponse);
        byte[] rawFixture = Files.readAllBytes(root.resolve("private/dpop-fixtures").resolve(observation.requestRef() + ".json"));
        Files.write(privateDir.resolve("fixture"), rawFixture, java.nio.file.StandardOpenOption.CREATE_NEW);
        String privateFixtureSha256 = JsonSupport.sha256(rawFixture);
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
        String status = leaked ? "fail" : DpopOracle.evaluate(
                JsonSupport.MAPPER.readTree(destination.resolve("observation.json").toFile()),
                rows(destination.resolve("events/telemetry/decisions.jsonl")), rawResponse, run);
        var summary = new LinkedHashMap<String, Object>(Map.of(
                "runId", run, "variant", variant, "privateCapture", privateDir.getFileName().toString(),
                "privateResponseSha256", privateResponseSha256, "privateFixtureSha256", privateFixtureSha256,
                "status", status, "channels", manifest));
        if (observation.initialRef() != null) {
            var replay = JsonSupport.MAPPER.createArrayNode();
            for (String ref : List.of(observation.initialRef(), observation.requestRef())) {
                replay.add(JsonSupport.MAPPER.readTree(root.resolve("private/dpop-replay/" + ref + ".json").toFile()));
            }
            Path replayFile = privateDir.resolve("replay.json");
            Files.write(replayFile, JsonSupport.MAPPER.writeValueAsBytes(replay), java.nio.file.StandardOpenOption.CREATE_NEW);
            summary.put("privateReplaySha256", JsonSupport.sha256(replayFile));
        }
        JsonSupport.validateResource("experiment-001/schemas/dpop-capture.schema.json",
                JsonSupport.MAPPER.valueToTree(summary), "DPoP capture");
        JsonSupport.writeJson(destination.resolve("capture.json"), summary);
        return status;
    }

    /** Re-checks exported and quarantined bytes and recomputes the oracle, never trusts status alone. */
    public String validate(Path destination, String expectedVariant) {
        try {
            if (Files.isSymbolicLink(destination)) return "inconclusive";
            JsonNode manifest = JsonSupport.MAPPER.readTree(destination.resolve("capture.json").toFile());
            JsonSupport.validateResource("experiment-001/schemas/dpop-capture.schema.json", manifest, "DPoP capture");
            if (!run.equals(manifest.path("runId").asText()) || !expectedVariant.equals(manifest.path("variant").asText()))
                return "inconclusive";
            Path privateDir = root.resolve("private/dpop-capture").resolve(manifest.required("privateCapture").asText());
            if (Files.isSymbolicLink(privateDir) || !Files.isDirectory(privateDir)) return "inconclusive";
            Path privateResponse = privateDir.resolve("response");
            if (Files.isSymbolicLink(privateResponse) || !Files.isRegularFile(privateResponse)
                    || !manifest.required("privateResponseSha256").asText().equals(JsonSupport.sha256(privateResponse))) return "inconclusive";
            Path privateFixture = privateDir.resolve("fixture");
            if (Files.isSymbolicLink(privateFixture) || !Files.isRegularFile(privateFixture)
                    || !manifest.required("privateFixtureSha256").asText().equals(JsonSupport.sha256(privateFixture))) return "inconclusive";
            JsonNode fixture = JsonSupport.MAPPER.readTree(privateFixture.toFile());
            if (fixture.size() != 6 || !expectedVariant.equals(fixture.required("variant").asText())) return "inconclusive";
            var key = com.nimbusds.jose.jwk.ECKey.parse(fixture.required("key").toString());
            if (key.isPrivate()) return "inconclusive";
            var discovery = new se.skltpnext.experiment001.metadata.MetadataStores(root).discover();
            var expectedKey = se.skltpnext.experiment001.authorization.CryptoMaterial.load(root).dpopKey();
            java.net.URI expectedUri = expectedVariant.startsWith("token-") ? discovery.tokenEndpoint()
                    : se.skltpnext.experiment001.ExperimentConfig.resourceUri(discovery.producerEndpoint());
            if ((!expectedVariant.equals("resource-disallowed-algorithm")
                    && !key.computeThumbprint().equals(expectedKey.computeThumbprint()))
                    || !expectedUri.toString().equals(fixture.required("uri").asText())) return "inconclusive";
            String proof = fixture.path("proof").isNull() ? null : fixture.required("proof").asText();
            String token = fixture.path("token").isNull() ? null : fixture.required("token").asText();
            if (!DpopFixtureOracle.valid(expectedVariant, expectedUri,
                    token, key, proof, java.time.Instant.parse(fixture.required("observedAt").asText()))) return "inconclusive";
            if (expectedVariant.startsWith("resource-")) {
                var jwt = com.nimbusds.jwt.SignedJWT.parse(token);
                if (!jwt.verify(new com.nimbusds.jose.crypto.ECDSAVerifier(discovery.authorizationServerSigningPublicKey()))
                        || !discovery.issuer().equals(jwt.getJWTClaimsSet().getIssuer())) return "inconclusive";
                var confirmation = com.nimbusds.oauth2.sdk.dpop.JWKThumbprintConfirmation.parse(jwt.getJWTClaimsSet());
                if (expectedVariant.equals("resource-bearer-token-as-dpop")) {
                    if (confirmation != null) return "inconclusive";
                } else if (confirmation == null || !confirmation.getValue().equals(key.computeThumbprint())) return "inconclusive";
            } else if (token != null) return "inconclusive";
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
                JsonSupport.validateResource("experiment-001/schemas/dpop-stimulus-observation.schema.json", observation, "DPoP observation");
                if (!expectedVariant.equals(observation.path("variant").asText())) return "inconclusive";
                if (expectedVariant.endsWith("replayed-jti")) {
                    if (!replayMatches(privateDir, manifest, observation, expectedUri, token, key, proof)) return "inconclusive";
                } else if (manifest.has("privateReplaySha256")) return "inconclusive";
                byte[] raw = Files.readAllBytes(privateResponse);
                byte[] exportedResponse = Files.readAllBytes(destination.resolve("http/negative.txt"));
                if (expectedVariant.equals("token-missing")) {
                    if (!Arrays.equals(exportedResponse, "private bearer response; see safe observation\n".getBytes(StandardCharsets.UTF_8))) return "inconclusive";
                } else if (!Arrays.equals(exportedResponse, raw)) return "inconclusive";
                result = DpopOracle.evaluate(observation,
                        rows(destination.resolve("events/telemetry/decisions.jsonl")), raw, run);
            }
            return result.equals(manifest.path("status").asText()) ? result : "inconclusive";
        } catch (Exception e) { return "inconclusive"; }
    }

    private static boolean replayMatches(Path privateDir, JsonNode manifest, JsonNode observation,
                                         URI uri, String token, ECKey key, String proof) throws Exception {
        Path replayFile = privateDir.resolve("replay.json");
        if (Files.isSymbolicLink(replayFile) || !Files.isRegularFile(replayFile)
                || !manifest.required("privateReplaySha256").asText().equals(JsonSupport.sha256(replayFile))) return false;
        JsonNode attempts = JsonSupport.MAPPER.readTree(replayFile.toFile());
        if (!attempts.isArray() || attempts.size() != 2 || proof == null) return false;
        var refs = List.of(observation.required("initialRef").asText(), observation.required("requestRef").asText());
        Instant previous = null;
        for (int i = 0; i < refs.size(); i++) {
            var attempt = attempts.get(i);
            var sentAt = Instant.parse(attempt.required("sentAt").asText());
            if (!refs.get(i).equals(attempt.required("requestRef").asText())
                    || !proof.equals(attempt.required("proof").asText())
                    || !uri.toString().equals(attempt.required("uri").asText())
                    || !(token == null ? "POST" : "GET").equals(attempt.required("method").asText())
                    || (previous != null && previous.isAfter(sentAt))
                    || !DpopFixtureOracle.valid(observation.required("variant").asText(), uri, token, key, proof, sentAt))
                return false;
            previous = sentAt;
        }
        return true;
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
