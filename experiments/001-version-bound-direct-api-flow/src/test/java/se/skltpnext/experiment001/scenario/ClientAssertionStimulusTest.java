package se.skltpnext.experiment001.scenario;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;
import se.skltpnext.experiment001.authorization.CryptoMaterial;
import se.skltpnext.experiment001.authorization.TlsMaterial;
import se.skltpnext.experiment001.cli.RuntimeEnvironment;
import se.skltpnext.experiment001.evidence.ClientAssertionOracle;
import se.skltpnext.experiment001.evidence.JsonSupport;
import com.fasterxml.jackson.databind.JsonNode;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.nio.file.Path;
import java.util.Map;
import static org.junit.jupiter.api.Assertions.*;

class ClientAssertionStimulusTest {
    @TempDir Path temp;
    @Test @Timeout(120)
    void runsAllVariantsWithFreshStateAndRecovery() throws Exception {
        var root = temp.resolve("runtime");
        CryptoMaterial.generate(root);
        TlsMaterial.generate(root);
        try (var environment = new RuntimeEnvironment(root, "authn-stimulus-test").start()) {
            var runner = new ClientAssertionStimulus(root, "authn-stimulus-test");
            var expected = Map.of("replayed-jti", "replay", "wrong-iss", "relation", "wrong-sub", "relation",
                    "wrong-audience", "relation", "expired", "time", "not-yet-valid", "time",
                    "bad-signature", "signature", "disallowed-algorithm", "algorithm", "missing-jti", "required-claim");
            for (var entry : expected.entrySet()) {
                var result = runner.run(entry.getKey());
                assertTrue(result.fixtureValid(), entry.getKey());
                assertTrue(result.requestRef().matches("AUTHN-[0-9a-f-]{36}"));
                Path rawResponse = root.resolve("private/authn-responses").resolve(result.requestRef() + ".txt");
                assertTrue(Files.readString(rawResponse).startsWith("401\n"), entry.getKey());
                assertEquals(0, se.skltpnext.experiment001.evidence.ObservationScanner.hits(
                        se.skltpnext.experiment001.evidence.ObservationScanner.scan(rawResponse,
                                root.resolve("private/canaries.jsonl"))), entry.getKey());
                assertEquals(401, result.negativeStatus(), entry.getKey());
                assertFalse(result.negativeHasToken(), entry.getKey());
                assertEquals(entry.getValue(), result.category(), entry.getKey());
                assertEquals(1, result.authDenials(), entry.getKey());
                assertEquals(0, result.tokenIssuances(), entry.getKey());
                var categories = rows(root.resolve("events/telemetry/authn-validation.jsonl"));
                var decisions = rows(root.resolve("events/telemetry/decisions.jsonl"));
                JsonNode observation = JsonSupport.MAPPER.valueToTree(result);
                byte[] rawHttp = Files.readAllBytes(rawResponse);
                Path exportedResponse = temp.resolve("authn-evidence").resolve(result.requestRef() + ".txt");
                var capture = se.skltpnext.experiment001.evidence.ClientAssertionChannelCapture.capture(rawHttp,
                        root.resolve("private/authn-stage").resolve(result.requestRef()),
                        root.resolve("private/canaries.jsonl"), exportedResponse);
                assertTrue(capture.exported(), entry.getKey());
                byte[] exportedHttp = Files.readAllBytes(exportedResponse);
                assertEquals("pass", ClientAssertionOracle.evaluate(observation, categories, decisions, exportedHttp, "authn-stimulus-test"));
                var invalidFixture = observation.deepCopy();
                ((com.fasterxml.jackson.databind.node.ObjectNode) invalidFixture).put("fixtureValid", false);
                assertEquals("inconclusive", ClientAssertionOracle.evaluate(invalidFixture, categories, decisions, rawHttp, "authn-stimulus-test"));
                var unclassifiedObservation = observation.deepCopy();
                ((com.fasterxml.jackson.databind.node.ObjectNode) unclassifiedObservation).put("category", "unclassified");
                assertEquals("inconclusive", ClientAssertionOracle.evaluate(unclassifiedObservation, categories, decisions, rawHttp, "authn-stimulus-test"));
                assertEquals("inconclusive", ClientAssertionOracle.evaluate(observation, categories, decisions, null, "authn-stimulus-test"));
                assertEquals("fail", ClientAssertionOracle.evaluate(observation, categories, decisions,
                        "200\n{}".getBytes(java.nio.charset.StandardCharsets.UTF_8), "authn-stimulus-test"));
                var noCategory = new ArrayList<>(categories);
                noCategory.removeIf(row -> result.requestRef().equals(row.path("requestRef").asText()));
                assertEquals("inconclusive", ClientAssertionOracle.evaluate(observation, noCategory, decisions, rawHttp, "authn-stimulus-test"));
                var forgedIssuance = new ArrayList<>(decisions);
                var denyRow = decisions.stream().filter(row -> result.requestRef().equals(row.path("variantId").asText())
                        && "deny".equals(row.path("result").asText())).findFirst().orElseThrow().deepCopy();
                ((com.fasterxml.jackson.databind.node.ObjectNode) denyRow).put("checkpoint", "authorization-server.token-issuance");
                ((com.fasterxml.jackson.databind.node.ObjectNode) denyRow).put("result", "allow");
                forgedIssuance.add(denyRow);
                assertEquals("fail", ClientAssertionOracle.evaluate(observation, categories, forgedIssuance, rawHttp, "authn-stimulus-test"));
                var contradictoryAuth = new ArrayList<>(decisions);
                var extraAuth = decisions.stream().filter(row -> result.requestRef().equals(row.path("variantId").asText())
                        && "deny".equals(row.path("result").asText())).findFirst().orElseThrow().deepCopy();
                ((com.fasterxml.jackson.databind.node.ObjectNode) extraAuth).put("result", "allow");
                contradictoryAuth.add(extraAuth);
                assertEquals("fail", ClientAssertionOracle.evaluate(observation, categories, contradictoryAuth, rawHttp, "authn-stimulus-test"));
                var wrongCategory = new ArrayList<JsonNode>();
                for (JsonNode decision : decisions) {
                    var copy = decision.deepCopy();
                    if (result.requestRef().equals(copy.path("variantId").asText()) && "deny".equals(copy.path("result").asText()))
                        ((com.fasterxml.jackson.databind.node.ObjectNode) copy).put("category", "authorization");
                    wrongCategory.add(copy);
                }
                assertEquals("fail", ClientAssertionOracle.evaluate(observation, categories, wrongCategory, rawHttp, "authn-stimulus-test"));
                var noDecision = new ArrayList<>(decisions);
                noDecision.removeIf(row -> result.requestRef().equals(row.path("variantId").asText()));
                assertEquals("inconclusive", ClientAssertionOracle.evaluate(observation, categories, noDecision, rawHttp, "authn-stimulus-test"));
                var mistyped = observation.deepCopy();
                ((com.fasterxml.jackson.databind.node.ObjectNode) mistyped).put("negativeHasToken", "false");
                assertEquals("inconclusive", ClientAssertionOracle.evaluate(mistyped, categories, decisions, rawHttp, "authn-stimulus-test"));
                var altered = observation.deepCopy();
                ((com.fasterxml.jackson.databind.node.ObjectNode) altered).put("negativeStatus", 200);
                assertEquals("fail", ClientAssertionOracle.evaluate(altered, categories, decisions, rawHttp, "authn-stimulus-test"));
                assertEquals(200, result.recoveryStatus(), entry.getKey());
                assertTrue(result.recoveryHasToken(), entry.getKey());
                if (entry.getKey().equals("replayed-jti")) {
                    assertEquals(200, result.initialStatus());
                    assertEquals(true, result.initialHasToken());
                } else {
                    assertNull(result.initialStatus());
                    assertNull(result.initialHasToken());
                }
            }
        }
    }
    private static List<JsonNode> rows(Path path) throws Exception {
        var result = new ArrayList<JsonNode>();
        for (String line : Files.readAllLines(path)) if (!line.isBlank()) result.add(JsonSupport.MAPPER.readTree(line));
        return result;
    }
}
