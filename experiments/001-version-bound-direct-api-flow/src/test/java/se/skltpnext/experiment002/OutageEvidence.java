package se.skltpnext.experiment002;

import com.fasterxml.jackson.databind.JsonNode;
import com.nimbusds.jwt.SignedJWT;
import se.skltpnext.experiment001.contract.ContractValidators;
import se.skltpnext.experiment001.evidence.JsonSupport;
import se.skltpnext.experiment001.evidence.ObservationScanner;
import se.skltpnext.experiment001.fixtures.SignedJwtFaults;
import se.skltpnext.experiment001.metadata.MetadataStores;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** Read closed channels from each process. Export only a checked summary. */
record OutageEvidence(Path temp, String run, String scenario) {
    private static final String AS = "authorization-server";
    private static final String REVOKED = "offline-revoked";
    private static final String INVALID = "bad-signature";
    private static final String STALE = "iam-stale";

    private boolean recovery() { return AsOutageTest.POLICY.equals(scenario); }

    private static boolean stopsBeforePolicy(String id) {
        return REVOKED.equals(id) || STALE.equals(id) || INVALID.equals(id);
    }

    private List<String> roles() {
        return !recovery() ? List.of("client", "issuer", "producer") : List.of("client", "issuer", "producer", "recovery");
    }

    void verify(Map<String, String> challenges) throws Exception {
        int channels = scan();
        var reads = switch (scenario) {
            case AsOutageTest.POLICY -> List.of("before", "offline-read", "offline-deny", "recovered");
            case AsOutageTest.REVOCATION -> List.of("before", "offline-read", REVOKED);
            case AsOutageTest.IAM_CACHE -> List.of("before", "offline-read", "iam-limit", STALE);
            case AsOutageTest.COMPARISON -> List.of("before", "offline-read", "iam-limit", INVALID, STALE, REVOKED);
            default -> throw new IllegalArgumentException("Unknown outage scenario");
        };
        var summary = new LinkedHashMap<String, Object>();
        summary.put("runId", run);
        summary.put("scenarioId", scenario);
        summary.put("release", "1.0.0");
        summary.put("validator", ContractValidators.kappaId());
        summary.put("asExitedBeforeOfflineChecks", true);
        summary.put("producerSurvived", true);
        summary.put("distinctReadProofs", checkBindings(reads));
        summary.put("requests", requests(reads));
        summary.put("policyDecisions", decisions(reads));
        if (AsOutageTest.REVOCATION.equals(scenario)) summary.put("revocation", revocationResult());
        if (AsOutageTest.IAM_CACHE.equals(scenario)) summary.put("iamCache", cacheResult(challenges.get(STALE)));
        if (AsOutageTest.COMPARISON.equals(scenario)) summary.put("comparison", compareErrors(challenges));
        summary.put("scannedChannels", channels);
        summary.put("hits", 0);
        summary.put("status", "pass");
        Path staged = temp.resolve("summary.json");
        JsonSupport.writeJson(staged, summary);
        assertEquals(0, ObservationScanner.hits(ObservationScanner.scan(staged, temp.resolve("registry"))));
        Path out = Files.createDirectories(Path.of("target/experiment-002")).resolve(run + ".json");
        Files.copy(staged, out);
        System.out.println("Verified: " + out);
    }

    private List<Map<String, Object>> requests(List<String> reads) throws Exception {
        var steps = new ArrayList<>(reads);
        steps.addFirst("issue");
        steps.add(2, "offline-issue");
        if (recovery()) steps.add(steps.indexOf("recovered"), "reissue");
        var events = rows("client", "phase-4/observations");
        var attempts = events.stream().filter(e -> e.required("kind").asText().equals("client-attempt")).toList();
        var completions = events.stream().filter(e -> e.required("kind").asText().equals("client-completion")).toList();
        var responses = events.stream().filter(e -> e.required("kind").asText().equals("client-response")).toList();
        assertEquals(steps, variants(attempts));
        assertEquals(steps, variants(completions));
        assertEquals(reads, variants(responses));
        var result = new ArrayList<Map<String, Object>>();
        for (int i = 0; i < steps.size(); i++) {
            String id = steps.get(i);
            String dependency = reads.contains(id) ? "producer" : AS;
            String outcome = id.equals("offline-issue") ? "transport-error" : "success";
            var end = completions.get(i);
            for (var event : List.of(attempts.get(i), end)) {
                assertEquals(dependency, event.required("dependency").asText());
                assertEquals(1, event.required("attempts").asInt());
            }
            assertEquals(outcome, end.required("result").asText());
            assertEquals(300, end.required("timeoutMillis").asInt());
            assertEquals(350, end.required("retryBudgetMillis").asInt());
            long duration = end.required("durationMillis").longValue();
            assertTrue(duration >= 0 && duration <= 350);
            var row = new LinkedHashMap<String, Object>();
            row.put("step", id);
            row.put("dependency", dependency);
            row.put("attempts", 1);
            row.put("transport", outcome);
            row.put("durationMillis", duration);
            if (reads.contains(id)) {
                var response = responses.get(reads.indexOf(id));
                assertTrue(response.required("contractPassed").asBoolean());
                if (stopsBeforePolicy(id)) assertTrue(response.required("internalDetailAbsent").asBoolean());
                int status = response.required("httpStatus").asInt();
                int expected = switch (id) {
                    case "offline-deny" -> 403;
                    case REVOKED, STALE, INVALID -> 401;
                    default -> 200;
                };
                assertEquals(expected, status);
                row.put("httpStatus", status);
            }
            result.add(row);
        }
        var failure = rows("client", "telemetry/decisions");
        assertEquals(List.of("offline-issue"), variants(failure));
        assertEquals("consumer.dependency.token", failure.getFirst().required("checkpoint").asText());
        assertEquals("transport-error", failure.getFirst().required("reason").asText());
        for (String role : !recovery() ? List.of("issuer") : List.of("issuer", "recovery")) {
            String id = role.equals("issuer") ? "issue" : "reissue";
            var calls = rows(role, "network/payload-call-ledger");
            assertEquals(List.of(id), variants(calls));
            checkReceiver(calls.getFirst(), AS, "POST", false);
            var issued = rows(role, "telemetry/decisions").stream()
                    .filter(e -> e.required("checkpoint").asText().equals("authorization-server.token-issuance")).toList();
            assertEquals(List.of(id), variants(issued));
            assertEquals("rfc9068-dpop-bound", issued.getFirst().required("reason").asText());
        }
        return result;
    }

    private List<String> decisions(List<String> reads) throws Exception {
        var calls = rows("producer", "network/payload-call-ledger");
        var audit = rows("producer", "audit/records");
        var decisions = rows("producer", "telemetry/decisions").stream()
                .filter(d -> d.required("checkpoint").asText().startsWith("producer.")).toList();
        assertEquals(reads, variants(calls));
        // Measure audit coverage for the new signature control without relaxing the other checks.
        var audited = variants(audit);
        assertEquals(audited.contains(INVALID) ? reads : reads.stream().filter(id -> !INVALID.equals(id)).toList(), audited);
        assertEquals(audit.size(), audit.stream().map(a -> a.required("auditRecordId").asText()).distinct().count());
        var metadata = rows("producer", "telemetry/metadata");
        for (String family : List.of("iam", "membership")) {
            var observations = metadata.stream().filter(m -> family.equals(m.required("family").asText())).toList();
            var expected = family.equals("membership") ? reads.stream().filter(id -> !stopsBeforePolicy(id)).toList() : reads;
            assertEquals(expected, variants(observations));
            for (var observation : observations) {
                String id = observation.required("variantId").asText();
                boolean renewed = family.equals("membership") && id.equals("iam-limit");
                assertEquals(REVOKED.equals(id) || renewed ? 2 : 1, observation.required("revision").asInt());
                assertEquals(STALE.equals(id) ? "deny" : "allow", observation.required("result").asText());
            }
        }
        for (String role : List.of("client", "producer")) {
            var checks = rows(role, "contract/validations");
            assertEquals(reads.stream().flatMap(id -> java.util.stream.Stream.of(id, id)).toList(), variants(checks));
            for (int i = 0; i < checks.size(); i++) {
                var check = checks.get(i);
                assertEquals(ContractValidators.kappaId(), check.required("validator").asText());
                assertEquals("pass", check.required("result").asText());
                assertEquals(i % 2 == 0 ? "request" : "response", check.required("phase").asText());
            }
        }
        var outcomes = new ArrayList<String>();
        for (int i = 0; i < reads.size(); i++) {
            String id = reads.get(i);
            if (stopsBeforePolicy(id)) continue;
            boolean allow = !id.equals("offline-deny");
            String outcome = allow ? "allow" : "deny";
            checkReceiver(calls.get(i), "producer-b", "GET", allow);
            var expected = new ArrayList<>(List.of("producer.token-validation/allow",
                    "producer.sender-constraint/allow", "producer.authorization/" + outcome));
            if (allow) expected.add("producer.business-operation/allow");
            var observed = decisions.stream().filter(d -> id.equals(d.required("variantId").asText())).toList();
            assertEquals(expected, observed.stream().map(d -> d.required("checkpoint").asText()
                    + "/" + d.required("result").asText()).toList());
            var record = audit.get(i);
            assertEquals("producer-b", record.required("decidingParty").asText());
            assertEquals("local-policy-" + outcome, record.required("reason").asText());
            for (String key : List.of("checkpoint", "result", "policyVersion", "reason"))
                assertEquals(observed.get(2).required(key), record.required(key));
            outcomes.add(record.required("result").asText());
        }
        return outcomes;
    }

    private Map<String, Object> compareErrors(Map<String, String> challenges) throws Exception {
        var ids = List.of(INVALID, STALE, REVOKED);
        var errors = rows("producer", "errors/external");
        assertEquals(ids, variants(errors));
        assertEquals(ids, List.copyOf(challenges.keySet()));
        var metadata = rows("producer", "telemetry/metadata").stream()
                .filter(row -> "iam".equals(row.required("family").asText())).toList();
        var issued = new MetadataStores(temp.resolve("fixture")).revision("iam", 1).required("issuedAt");
        IamCacheEvidence.checkAges(Instant.parse(issued.asText()), metadata.stream()
                .filter(row -> !List.of(INVALID, REVOKED).contains(row.required("variantId").asText())).toList());
        var decisions = rows("producer", "telemetry/decisions");
        var audit = rows("producer", "audit/records");
        var calls = rows("producer", "network/payload-call-ledger");
        var comparison = new ArrayList<Map<String, Object>>();
        for (var error : errors) {
            String id = error.required("variantId").asText();
            var iam = forVariant(metadata, id).getFirst();
            var call = forVariant(calls, id).getFirst();
            var records = forVariant(audit, id);
            var events = forVariant(decisions, id);
            if (INVALID.equals(id)) {
                checkInvalidSignature(iam, events, call);
                if (!records.isEmpty()) {
                    assertEquals("producer-b", records.getFirst().required("decidingParty").asText());
                    for (String field : List.of("checkpoint", "result", "reason"))
                        assertEquals(events.getLast().required(field), records.getFirst().required(field));
                }
            } else if (STALE.equals(id)) {
                IamCacheEvidence.checkDenial(events, records.getFirst(), call);
            } else {
                checkRevocation(iam, events, records.getFirst(), call);
            }
            comparison.add(compareError(error, challenges.get(id), iam, events, records, call));
        }
        return Map.of("cases", comparison,
                "allDenialsAudited", variants(audit).containsAll(ids),
                "allChallengesDpop", challenges.values().stream().allMatch("dpop-invalid-token"::equals),
                "staleReportedAsInvalidToken", challenges.get(STALE).endsWith("-invalid-token"));
    }

    private static List<JsonNode> forVariant(List<JsonNode> rows, String id) {
        return rows.stream().filter(row -> id.equals(row.required("variantId").asText())).toList();
    }

    static void checkInvalidSignature(JsonNode iam, List<JsonNode> decisions, JsonNode call) {
        assertEquals("source-unavailable", iam.required("cacheState").asText());
        assertEquals(30000, iam.required("ageMillis").longValue());
        assertEquals(25000, iam.required("cacheAgeMillis").longValue());
        assertEquals(List.of("metadata.iam/allow/valid", "producer.token-validation/deny/bad-signature"),
                decisions.stream().map(d -> d.required("checkpoint").asText() + "/" + d.required("result").asText()
                        + "/" + d.required("reason").asText()).toList());
        assertEquals("token_validation", decisions.getLast().required("category").asText());
        checkReceiver(call, "producer-b", "GET", false);
    }

    static Map<String, Object> compareError(JsonNode error, String challenge, JsonNode iam, List<JsonNode> decisions,
                                            List<JsonNode> records, JsonNode call) {
        assertEquals(401, error.required("status").asInt());
        assertEquals("urn:skltp-next:experiment-001:error:invalid-token", error.required("problemType").asText());
        assertEquals(challenge, error.required("challengeClass").asText());
        String id = error.required("variantId").asText();
        if (!STALE.equals(id)) assertEquals("dpop-invalid-token", challenge);
        else assertTrue(Set.of("dpop-invalid-token", "bearer-invalid-token").contains(challenge));
        var denial = decisions.stream().filter(d -> "deny".equals(d.required("result").asText())).findFirst().orElseThrow();
        return Map.of("step", id, "httpStatus", error.required("status"), "problemType", error.required("problemType"),
                "challengeClass", challenge, "iamRevision", iam.required("revision"), "ageMillis", iam.required("ageMillis"),
                "checkpoint", denial.required("checkpoint"), "reason", denial.required("reason"),
                "auditReasons", records.stream().map(r -> r.required("reason").asText()).toList(),
                "payloadReceived", call.required("apiDataReceived"));
    }

    private Map<String, Object> cacheResult(String challenge) throws Exception {
        var iam = rows("producer", "telemetry/metadata").stream()
                .filter(row -> "iam".equals(row.required("family").asText())).toList();
        var decisions = rows("producer", "telemetry/decisions").stream()
                .filter(row -> STALE.equals(row.required("variantId").asText())).toList();
        var errors = rows("producer", "errors/external");
        assertEquals(List.of(STALE), variants(errors));
        var error = errors.getFirst();
        assertEquals(401, error.required("status").asInt());
        assertEquals("urn:skltp-next:experiment-001:error:invalid-token", error.required("problemType").asText());
        assertEquals(challenge, error.required("challengeClass").asText());
        var revision = new MetadataStores(temp.resolve("fixture")).revision("iam", 1);
        assertEquals("active", revision.required("authorizationServerSigningKeyStatus").asText());
        Instant issued = Instant.parse(revision.required("issuedAt").asText());
        var audit = rows("producer", "audit/records").getLast();
        var call = rows("producer", "network/payload-call-ledger").getLast();
        return Map.of("observations", IamCacheEvidence.checkAges(issued, iam),
                "denial", IamCacheEvidence.checkDenial(decisions, audit, call), "challengeClass", challenge);
    }

    private Map<String, Object> revocationResult() throws Exception {
        var iam = rows("producer", "telemetry/metadata").stream()
                .filter(row -> REVOKED.equals(row.required("variantId").asText())).toList();
        var decisions = rows("producer", "telemetry/decisions").stream()
                .filter(row -> REVOKED.equals(row.required("variantId").asText())).toList();
        var errors = rows("producer", "errors/external");
        assertEquals(List.of(REVOKED), variants(errors));
        assertEquals("dpop-invalid-token", errors.getFirst().required("challengeClass").asText());
        assertEquals(401, errors.getFirst().required("status").asInt());
        assertEquals(1, iam.size());
        var audit = rows("producer", "audit/records").getLast();
        var call = rows("producer", "network/payload-call-ledger").getLast();
        return checkRevocation(iam.getFirst(), decisions, audit, call);
    }

    static Map<String, Object> checkRevocation(JsonNode iam, List<JsonNode> decisions, JsonNode audit, JsonNode call) {
        assertEquals("iam", iam.required("family").asText());
        assertEquals(2, iam.required("revision").asInt());
        assertEquals("invalidated", iam.required("cacheState").asText());
        assertEquals("allow", iam.required("result").asText());
        assertEquals(1000, iam.required("propagationMillis").asLong());
        assertTrue(iam.required("ageMillis").longValue() <= iam.required("maxStalenessMillis").longValue());
        assertEquals(List.of("metadata.iam/allow/valid", "producer.token-validation/deny/signing-key-revoked"),
                decisions.stream().map(d -> d.required("checkpoint").asText() + "/" + d.required("result").asText()
                        + "/" + d.required("reason").asText()).toList());
        var denial = decisions.getLast();
        assertEquals("token_validation", denial.required("category").asText());
        assertEquals("producer-b", audit.required("decidingParty").asText());
        for (String key : List.of("checkpoint", "result", "reason"))
            assertEquals(denial.required(key), audit.required(key));
        checkReceiver(call, "producer-b", "GET", false);
        return Map.of("iamRevision", iam.required("revision"), "cacheState", iam.required("cacheState"),
                "logicalMillis", iam.required("propagationMillis"), "metadataAgeMillis", iam.required("ageMillis"),
                "checkpoint", denial.required("checkpoint"), "reason", denial.required("reason"),
                "auditResult", audit.required("result"), "payloadReceived", call.required("apiDataReceived"));
    }

    static void checkReceiver(JsonNode row, String receiver, String method, boolean payload) {
        assertEquals(receiver, row.required("receiver").asText());
        assertEquals(method, row.required("method").asText());
        assertTrue(row.required("apiDataReceived").isBoolean());
        assertEquals(payload, row.required("apiDataReceived").booleanValue());
    }

    private static List<String> variants(List<JsonNode> rows) {
        return rows.stream().map(e -> e.required("variantId").asText()).toList();
    }

    private List<JsonNode> rows(String role, String channel) throws Exception {
        List<JsonNode> result = new ArrayList<>();
        for (String line : Files.readAllLines(temp.resolve(role + "/events/" + channel + ".jsonl"))) {
            var event = JsonSupport.MAPPER.readTree(line);
            assertEquals(run, event.required("runId").textValue());
            assertEquals(scenario, event.required("scenarioId").textValue());
            result.add(event);
        }
        return result;
    }

    // Compare actual issuer and receiver registrations without putting values in assertion diagnostics.
    private int checkBindings(List<String> reads) throws Exception {
        int readCount = reads.size();
        var original = registered("issuer", "access_token");
        assertEquals(1, original.size());
        var expected = new ArrayList<>(java.util.Collections.nCopies(recovery() ? readCount - 1 : readCount, original.getFirst()));
        if (reads.contains(INVALID)) expected.set(reads.indexOf(INVALID), SignedJwtFaults.badSignature(original.getFirst()));
        if (recovery()) {
            var fresh = registered("recovery", "access_token");
            assertEquals(1, fresh.size());
            expected.add(fresh.getFirst());
        }
        assertTrue(registered("producer", "access_token").equals(expected), "Unexpected issuer or token change");
        var proofs = registered("producer", "dpop_proof");
        if (!recovery()) {
            // All pre-policy denials come last and stop before reading the proof.
            int validated = (int) reads.stream().takeWhile(id -> !stopsBeforePolicy(id)).count();
            assertEquals(validated, proofs.size());
            var sent = new java.util.LinkedHashSet<String>();
            for (String proof : registered("client", "dpop_proof")) {
                if ("GET".equals(SignedJWT.parse(proof).getJWTClaimsSet().getStringClaim("htm"))) sent.add(proof);
            }
            assertEquals(readCount, sent.size());
            assertTrue(List.copyOf(sent).subList(0, validated).equals(proofs));
            return sent.size();
        }
        assertEquals(4, proofs.size());
        assertEquals(4, new HashSet<>(proofs).size());
        return proofs.size();
    }

    private List<String> registered(String role, String type) throws Exception {
        var values = new ArrayList<String>();
        for (String line : Files.readAllLines(temp.resolve(role + "/private/canaries.jsonl"))) {
            var item = JsonSupport.MAPPER.readTree(line);
            if (type.equals(item.required("type").asText())) values.add(item.required("value").textValue());
        }
        return values;
    }

    private int scan() throws Exception {
        Path registry = temp.resolve("registry");
        var canaries = new ArrayList<String>();
        Set<String> types = new HashSet<>();
        canaries.addAll(Files.readAllLines(temp.resolve("fixture/private/canaries.jsonl")));
        for (String role : roles())
            canaries.addAll(Files.readAllLines(temp.resolve(role + "/private/canaries.jsonl")));
        for (String line : canaries) types.add(JsonSupport.MAPPER.readTree(line).required("type").asText());
        assertTrue(types.containsAll(ObservationScanner.CLASSES));
        Files.write(registry, canaries);
        int scanned = 0;
        for (String role : roles()) {
            Path root = temp.resolve(role);
            assertTrue(Files.notExists(root.resolve("events/errors/harness.jsonl")));
            var channels = new ArrayList<Path>();
            if (!role.equals("client")) channels.add(root.resolve("console.log"));
            try (var files = Files.walk(root.resolve("events"))) {
                channels.addAll(files.filter(Files::isRegularFile).toList());
            }
            for (var file : channels) {
                assertEquals(0, ObservationScanner.hits(ObservationScanner.scan(file, registry)), "Leakage check");
                scanned++;
            }
        }
        return scanned;
    }
}
