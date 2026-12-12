package se.skltpnext.experiment001.scenario;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;
import se.skltpnext.experiment001.authorization.CryptoMaterial;
import se.skltpnext.experiment001.authorization.TlsMaterial;
import se.skltpnext.experiment001.cli.RuntimeEnvironment;
import se.skltpnext.experiment001.evidence.DpopOracle;
import se.skltpnext.experiment001.evidence.JsonSupport;
import se.skltpnext.experiment001.evidence.ObservationScanner;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class DpopStimulusIntegrationTest {
    @TempDir Path temp;
    @Test @Timeout(180)
    void allEighteenVariantsUseTheCorrectEndpointAndRecover() throws Exception {
        Path root = temp.resolve("runtime");
        CryptoMaterial.generate(root); TlsMaterial.generate(root);
        assertEquals(18, DpopOracle.variants().size());
        assertEquals(DpopOracle.variants(), DpopStimulus.variants());
        try (var environment = new RuntimeEnvironment(root, "dpop-extended-test").start()) {
            var runner = new DpopStimulus(root, "dpop-extended-test");
            for (String variant : DpopOracle.variants().stream().sorted().toList()) {
                var result = runner.run(variant);
                assertTrue(result.fixtureValid(), variant + " fixture");
                JsonNode obs = JsonSupport.MAPPER.valueToTree(result);
                List<JsonNode> decisions = rows(root.resolve("events/telemetry/decisions.jsonl"));
                byte[] response = Files.readAllBytes(root.resolve("private/dpop-responses").resolve(result.requestRef() + ".txt"));
                assertEquals("pass", DpopOracle.evaluate(obs, decisions, response, "dpop-extended-test"), variant + " " + obs);
                if (variant.endsWith("replayed-jti")) {
                    assertEquals("fail", DpopOracle.evaluate(obs, decisions.reversed(), response, "dpop-extended-test"), variant);
                }
                if (variant.startsWith("resource-")) {
                    var wrongReason = decisions.stream().map(row -> {
                        if (!result.requestRef().equals(row.path("variantId").asText())
                                || !"producer.sender-constraint".equals(row.path("checkpoint").asText())) return row;
                        ObjectNode copy = row.deepCopy();
                        return copy.put("reason", "synthetic-internal-error");
                    }).toList();
                    assertEquals("fail", DpopOracle.evaluate(obs, wrongReason, response, "dpop-extended-test"), variant);
                }
                assertEquals("inconclusive", DpopOracle.evaluate(obs, decisions, null, "dpop-extended-test"));
                var changed = obs.deepCopy();
                ((com.fasterxml.jackson.databind.node.ObjectNode) changed).put("negativeStatus", 418);
                assertEquals("fail", DpopOracle.evaluate(changed, decisions, response, "dpop-extended-test"));
                var forged = new ArrayList<>(decisions);
                JsonNode decision = decisions.stream().filter(r -> result.requestRef().equals(r.path("variantId").asText())).findFirst().orElseThrow();
                var fake = decision.deepCopy();
                ((com.fasterxml.jackson.databind.node.ObjectNode) fake).put("component", result.endpoint().equals("token") ? "authorization-server" : "producer");
                ((com.fasterxml.jackson.databind.node.ObjectNode) fake).put("checkpoint", result.endpoint().equals("token") ? "authorization-server.token-issuance" : "producer.authorization");
                forged.add(fake);
                if (!variant.equals("token-missing")) assertEquals("fail", DpopOracle.evaluate(obs, forged, response, "dpop-extended-test"), variant);
                Path safe = temp.resolve("safe-" + variant + ".json");
                Files.writeString(safe, JsonSupport.compact(obs));
                assertEquals(0, ObservationScanner.hits(ObservationScanner.scan(safe, root.resolve("private/canaries.jsonl"))), variant);
                // The bearer control intentionally contains an access token; it stays private and is not exported.
                if (!variant.equals("token-missing")) {
                    Path responsePath = root.resolve("private/dpop-responses").resolve(result.requestRef() + ".txt");
                    assertEquals(0, ObservationScanner.hits(ObservationScanner.scan(responsePath, root.resolve("private/canaries.jsonl"))), variant);
                }
            }
        }
    }
    private static List<JsonNode> rows(Path path) throws Exception {
        var rows = new ArrayList<JsonNode>();
        for (String line : Files.readAllLines(path)) if (!line.isBlank()) rows.add(JsonSupport.MAPPER.readTree(line));
        return rows;
    }
}
