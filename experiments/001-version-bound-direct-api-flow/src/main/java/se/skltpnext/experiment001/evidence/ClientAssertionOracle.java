package se.skltpnext.experiment001.evidence;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Independent expected outcomes; inputs are safe observations and closed server event rows. */
public final class ClientAssertionOracle {
    private static final Map<String, String> EXPECTED = Map.of(
            "replayed-jti", "replay", "wrong-iss", "relation", "wrong-sub", "relation",
            "wrong-audience", "relation", "expired", "time", "not-yet-valid", "time",
            "bad-signature", "signature", "disallowed-algorithm", "algorithm", "missing-jti", "required-claim");
    private ClientAssertionOracle() { }

    /** Independent completeness set from the existing E001-AUTHN-001 specification. */
    public static Set<String> variants() { return EXPECTED.keySet(); }

    public static String evaluate(JsonNode observation, List<JsonNode> categories, List<JsonNode> decisions,
                                  byte[] negativeHttp, String run) {
        try {
            JsonSupport.validateResource("experiment-001/schemas/authn-stimulus-observation.schema.json",
                    observation, "AUTHN stimulus observation");
            if (!observation.required("fixtureValid").asBoolean() || observation.path("category").isNull()
                    || negativeHttp == null) return "inconclusive";
            String http = new String(negativeHttp, java.nio.charset.StandardCharsets.UTF_8);
            int lineEnd = http.indexOf('\n');
            if (lineEnd < 0) return "inconclusive";
            int httpStatus = Integer.parseInt(http.substring(0, lineEnd));
            JsonNode httpBody = JsonSupport.MAPPER.readTree(http.substring(lineEnd + 1));
            if (httpBody == null || !httpBody.isObject()) return "inconclusive";
            String variant = observation.required("variant").asText();
            String expected = EXPECTED.get(variant);
            if (expected == null) return "inconclusive";
            String request = reference(observation.required("requestRef"));
            String recovery = reference(observation.required("recoveryRef"));
            String initial = observation.path("initialRef").isNull() ? null : reference(observation.required("initialRef"));
            if (Set.of(request, recovery).size() != 2 || (initial != null && (initial.equals(request) || initial.equals(recovery))))
                return "inconclusive";
            if (variant.equals("replayed-jti") != (initial != null)) return "inconclusive";
            var matching = categories.stream().filter(r -> run.equals(r.path("runId").asText())
                    && "E001-AUTHN-001".equals(r.path("scenarioId").asText())
                    && request.equals(r.path("requestRef").asText())).toList();
            if (matching.size() != 1) return "inconclusive";
            JsonSupport.validateResource("experiment-001/schemas/authn-validation-phase-7.schema.json", matching.getFirst(), "AUTHN category");
            if ("unclassified".equals(matching.getFirst().path("category").asText())
                    || "unclassified".equals(observation.path("category").asText())) return "inconclusive";
            long deny = count(decisions, run, request, "authorization-server.client-authentication", "deny");
            long issued = count(decisions, run, request, "authorization-server.token-issuance", null);
            long recoveryIssued = count(decisions, run, recovery, "authorization-server.token-issuance", "allow");
            long initialIssued = initial == null ? 0 : count(decisions, run, initial, "authorization-server.token-issuance", "allow");
            long authentication = count(decisions, run, request, "authorization-server.client-authentication", null);
            long recoveryAuth = count(decisions, run, recovery, "authorization-server.client-authentication", null);
            long initialAuth = initial == null ? 0 : count(decisions, run, initial, "authorization-server.client-authentication", null);
            long negativeTyped = typed(decisions, run, request, "authorization-server.client-authentication", "client_authentication", "deny", "invalid-client-or-proof");
            long recoveryTyped = typed(decisions, run, recovery, "authorization-server.client-authentication", "client_authentication", "allow", "private-key-jwt-valid");
            long recoveryTokenTyped = typed(decisions, run, recovery, "authorization-server.token-issuance", "token_issuance", "allow", "rfc9068-bearer");
            long initialTyped = initial == null ? 0 : typed(decisions, run, initial, "authorization-server.client-authentication", "client_authentication", "allow", "private-key-jwt-valid");
            long initialTokenTyped = initial == null ? 0 : typed(decisions, run, initial, "authorization-server.token-issuance", "token_issuance", "allow", "rfc9068-bearer");
            if (authentication == 0 || recoveryAuth == 0 || (initial != null && initialAuth == 0)) return "inconclusive";
            boolean matches = expected.equals(matching.getFirst().path("category").asText())
                    && expected.equals(observation.required("category").asText())
                    && observation.required("negativeStatus").asInt() == 401
                    && httpStatus == 401
                    && "urn:skltp-next:experiment-001:error:invalid-client".equals(httpBody.path("type").asText())
                    && !httpBody.has("access_token")
                    && !observation.required("negativeHasToken").asBoolean()
                    && authentication == 1 && deny == 1 && negativeTyped == 1 && issued == 0
                    && recoveryAuth == 1 && recoveryTyped == 1 && recoveryIssued == 1 && recoveryTokenTyped == 1
                    && count(decisions, run, recovery, "authorization-server.token-issuance", null) == 1
                    && observation.required("authDenials").asInt() == deny
                    && observation.required("tokenIssuances").asInt() == issued
                    && observation.required("recoveryStatus").asInt() == 200
                    && observation.required("recoveryHasToken").asBoolean();
            if (initial != null) matches &= initialAuth == 1 && initialTyped == 1 && initialIssued == 1 && initialTokenTyped == 1
                    && count(decisions, run, initial, "authorization-server.token-issuance", null) == 1
                    && observation.required("initialStatus").asInt() == 200
                    && observation.required("initialHasToken").asBoolean();
            else matches &= observation.path("initialStatus").isNull() && observation.path("initialHasToken").isNull();
            return matches ? "pass" : "fail";
        } catch (Exception e) { return "inconclusive"; }
    }

    private static String reference(JsonNode node) {
        String value = node.asText();
        if (!value.matches("AUTHN-[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}"))
            throw new IllegalArgumentException("Invalid reference");
        return value;
    }
    private static long typed(List<JsonNode> rows, String run, String ref, String checkpoint,
                              String category, String result, String reason) {
        return rows.stream().filter(r -> run.equals(r.path("runId").asText())
                && "E001-AUTHN-001".equals(r.path("scenarioId").asText())
                && ref.equals(r.path("variantId").asText())
                && "authorization-server".equals(r.path("component").asText())
                && "E001-RELEASE".equals(r.path("releaseId").asText())
                && checkpoint.equals(r.path("checkpoint").asText())
                && category.equals(r.path("category").asText())
                && result.equals(r.path("result").asText())
                && reason.equals(r.path("reason").asText())).count();
    }
    private static long count(List<JsonNode> rows, String run, String ref, String checkpoint, String result) {
        return rows.stream().filter(r -> run.equals(r.path("runId").asText())
                && "E001-AUTHN-001".equals(r.path("scenarioId").asText())
                && ref.equals(r.path("variantId").asText())
                && "authorization-server".equals(r.path("component").asText())
                && checkpoint.equals(r.path("checkpoint").asText())
                && (result == null || result.equals(r.path("result").asText()))).count();
    }
}
