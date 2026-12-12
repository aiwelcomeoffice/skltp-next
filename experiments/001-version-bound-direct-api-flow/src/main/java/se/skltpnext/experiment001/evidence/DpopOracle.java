package se.skltpnext.experiment001.evidence;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.List;
import java.util.Set;

/** Independent expected endpoint outcomes and security checkpoints for E001-DPOP-001. */
public final class DpopOracle {
    private static final Set<String> TOKEN = Set.of("token-missing", "token-bad-signature",
            "token-disallowed-algorithm", "token-wrong-htm", "token-wrong-htu", "token-invalid-time", "token-replayed-jti");
    private static final Set<String> RESOURCE = Set.of("resource-missing", "resource-bad-signature",
            "resource-disallowed-algorithm", "resource-wrong-key", "resource-wrong-ath", "resource-wrong-htm",
            "resource-wrong-htu", "resource-invalid-time", "resource-replayed-jti", "resource-dpop-token-as-bearer",
            "resource-bearer-token-as-dpop");
    private DpopOracle() { }
    public static Set<String> variants() { var all = new java.util.HashSet<>(TOKEN); all.addAll(RESOURCE); return Set.copyOf(all); }

    public static String evaluate(JsonNode obs, List<JsonNode> events, byte[] privateResponse, String run) {
        try {
            String variant = obs.required("variant").asText();
            if (!variants().contains(variant) || !obs.required("fixtureValid").isBoolean()
                    || !obs.required("fixtureValid").asBoolean() || privateResponse == null) return "inconclusive";
            String request = ref(obs.required("requestRef")), recovery = ref(obs.required("recoveryRef"));
            String initial = obs.path("initialRef").isNull() ? null : ref(obs.required("initialRef"));
            if (request.equals(recovery) || initial != null && (initial.equals(request) || initial.equals(recovery))
                    || variant.endsWith("replayed-jti") != (initial != null)) return "inconclusive";
            String text = new String(privateResponse, java.nio.charset.StandardCharsets.UTF_8);
            int line = text.indexOf('\n');
            if (line < 0) return "inconclusive";
            int status = Integer.parseInt(text.substring(0, line));
            JsonNode body = JsonSupport.MAPPER.readTree(text.substring(line + 1));
            if (body == null || !body.isObject()) return "inconclusive";
            boolean tokenEndpoint = TOKEN.contains(variant);
            if (!(tokenEndpoint ? "token" : "resource").equals(obs.required("endpoint").asText())) return "fail";
            String component = tokenEndpoint ? "authorization-server" : "producer";
            String checkpoint = component + ".sender-constraint";
            if (status >= 500 || count(events, run, request, component, component + ".internal", null) != 0)
                return "inconclusive";
            boolean missing = variant.equals("token-missing");
            String scheme = tokenEndpoint ? "none" : variant.equals("resource-dpop-token-as-bearer") ? "Bearer" : "DPoP";
            String expectedType = tokenEndpoint ? (missing ? "Bearer" : "none")
                    : variant.equals("resource-bearer-token-as-dpop") ? "Bearer" : "DPoP";
            if (!scheme.equals(obs.required("scheme").asText()) || !expectedType.equals(obs.required("tokenType").asText())) return "fail";
            boolean responseHasToken = body.has("access_token");
            boolean bound = responseHasToken && com.nimbusds.jwt.SignedJWT.parse(body.required("access_token").asText())
                    .getJWTClaimsSet().getClaim("cnf") != null;
            if (status != obs.required("negativeStatus").asInt() || !obs.required("expectedHttp").asBoolean()
                    || !obs.required("initialExpected").asBoolean() || !obs.required("recoverySuccess").asBoolean()) return "fail";
            if (obs.required("recoveryStatus").asInt() != 200 || (initial != null && obs.required("initialStatus").asInt() != 200)) return "fail";
            if (tokenEndpoint) {
                if (missing) {
                    if (status != 200 || !responseHasToken || bound || !"Bearer".equals(body.path("token_type").asText())
                            || !obs.required("negativeHasToken").asBoolean() || obs.required("boundToken").asBoolean()) return "fail";
                    if (count(events, run, request, component, checkpoint, null) != 0
                            || typed(events, run, request, component, "authorization-server.token-issuance", "token_issuance", "allow", "rfc9068-bearer") != 1) return "fail";
                } else {
                    if (status != 401 || responseHasToken || obs.required("negativeHasToken").asBoolean()
                            || count(events, run, request, component, "authorization-server.token-issuance", null) != 0
                            || typed(events, run, request, component, checkpoint, "sender_constraint", "deny", "invalid-dpop-proof") != 1
                            || count(events, run, request, component, checkpoint, null) != 1) return "fail";
                }
                if (typed(events, run, recovery, component, "authorization-server.token-issuance", "token_issuance", "allow", "rfc9068-dpop-bound") != 1) return "fail";
                if (initial != null && typed(events, run, initial, component, "authorization-server.token-issuance", "token_issuance", "allow", "rfc9068-dpop-bound") != 1) return "fail";
            } else {
                if (status != 401 || responseHasToken || obs.required("negativeHasToken").asBoolean()
                        || !"urn:skltp-next:experiment-001:error:sender-constraint".equals(body.path("type").asText())
                        || obs.required("boundToken").asBoolean() == variant.equals("resource-bearer-token-as-dpop")
                        || count(events, run, request, component, checkpoint, null) != 1
                        || count(events, run, request, component, checkpoint, "deny") != 1
                        || count(events, run, request, component, "producer.authorization", null) != 0
                        || count(events, run, request, component, "producer.business-operation", null) != 0) return "fail";
                String reason = switch (variant) {
                    case "resource-missing" -> "dpop-proof-required";
                    case "resource-dpop-token-as-bearer" -> "dpop-token-requires-dpop-scheme";
                    case "resource-bearer-token-as-dpop" -> "cnf-jkt-required";
                    default -> "dpop-key-or-proof-mismatch";
                };
                if (typed(events, run, request, component, checkpoint, "sender_constraint", "deny", reason) != 1
                        || typed(events, run, recovery, component, "producer.authorization", "authorization", "allow", "local-policy-allow") != 1
                        || count(events, run, recovery, component, "producer.business-operation", "allow") != 1) return "fail";
                if (initial != null && count(events, run, initial, component, "producer.business-operation", "allow") != 1) return "fail";
            }
            if (initial != null) {
                String success = tokenEndpoint ? "authorization-server.token-issuance" : "producer.business-operation";
                // JSONL order reflects the server decisions for these sequential requests.
                var sequence = events.stream()
                        .filter(row -> matches(row, run, initial, component, success, "allow")
                                || matches(row, run, request, component, checkpoint, "deny")
                                || matches(row, run, recovery, component, success, "allow"))
                        .map(row -> row.path("variantId").asText()).toList();
                if (!sequence.equals(List.of(initial, request, recovery))) return "fail";
            }
            return "pass";
        } catch (Exception e) { return "inconclusive"; }
    }
    private static String ref(JsonNode n) {
        String s = n.asText();
        if (!s.matches("DPOP-[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")) throw new IllegalArgumentException();
        return s;
    }
    private static boolean matches(JsonNode r, String run, String ref, String component, String checkpoint, String result) {
        return run.equals(r.path("runId").asText()) && "E001-DPOP-001".equals(r.path("scenarioId").asText())
                && ref.equals(r.path("variantId").asText()) && component.equals(r.path("component").asText())
                && checkpoint.equals(r.path("checkpoint").asText()) && (result == null || result.equals(r.path("result").asText()));
    }
    private static long count(List<JsonNode> rows, String run, String ref, String component, String checkpoint, String result) {
        return rows.stream().filter(r -> matches(r, run, ref, component, checkpoint, result)).count();
    }
    private static long typed(List<JsonNode> rows, String run, String ref, String component, String checkpoint,
                              String category, String result, String reason) {
        return rows.stream().filter(r -> matches(r, run, ref, component, checkpoint, result)
                && category.equals(r.path("category").asText()) && reason.equals(r.path("reason").asText())).count();
    }
}
