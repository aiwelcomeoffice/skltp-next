package se.skltpnext.experiment001.authorization;

import se.skltpnext.experiment001.dependency.DoubleFault;
import se.skltpnext.experiment001.evidence.PhaseFourEvents;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.nimbusds.jose.JOSEObjectType;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.ECDSASigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.nimbusds.oauth2.sdk.auth.ClientAuthenticationMethod;
import com.nimbusds.oauth2.sdk.auth.JWTAuthenticationClaimsSet;
import com.nimbusds.oauth2.sdk.auth.PrivateKeyJWT;
import com.nimbusds.oauth2.sdk.auth.Secret;
import com.nimbusds.oauth2.sdk.auth.verifier.ClientAuthenticationVerifier;
import com.nimbusds.oauth2.sdk.auth.verifier.ClientCredentialsSelector;
import com.nimbusds.oauth2.sdk.auth.verifier.Context;
import com.nimbusds.oauth2.sdk.auth.verifier.ExpendedJTIChecker;
import com.nimbusds.oauth2.sdk.auth.verifier.Hint;
import com.nimbusds.oauth2.sdk.auth.verifier.InvalidClientException;
import com.nimbusds.oauth2.sdk.auth.verifier.JWTAudienceCheck;
import com.nimbusds.oauth2.sdk.dpop.JWKThumbprintConfirmation;
import com.nimbusds.oauth2.sdk.dpop.DefaultDPoPProofFactory;
import com.nimbusds.oauth2.sdk.dpop.verifiers.DPoPIssuer;
import com.nimbusds.oauth2.sdk.dpop.verifiers.DPoPTokenRequestVerifier;
import com.nimbusds.oauth2.sdk.dpop.verifiers.InMemoryDPoPSingleUseChecker;
import com.nimbusds.oauth2.sdk.id.Audience;
import com.nimbusds.oauth2.sdk.id.ClientID;
import com.nimbusds.oauth2.sdk.id.JWTID;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import se.skltpnext.experiment001.ExperimentConfig;
import se.skltpnext.experiment001.evidence.CanaryRegistry;
import se.skltpnext.experiment001.evidence.JsonSupport;
import se.skltpnext.experiment001.metadata.MetadataStores;
import se.skltpnext.experiment001.telemetry.TelemetryRecorder;

import java.io.IOException;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.security.PublicKey;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.time.Clock;
import java.time.Duration;

public final class AuthorizationServerDouble implements HttpHandler {
    private final Path runtimeRoot;
    private final String runId;
    private final URI tokenEndpoint;
    private final CryptoMaterial material;
    private final MetadataStores metadataStores;
    private final Clock assertionClock;
    private volatile InMemoryDPoPSingleUseChecker dpopChecker;
    private static final long ASSERTION_CLOCK_SKEW_SECONDS = 2;
    private volatile AssertionReplayRegistry assertionReplay;
    private DoubleFault fault = DoubleFault.NONE;
    public synchronized void setFault(DoubleFault value) { fault = value; }
    public synchronized void drain() { /* Acquiring the handler lock proves completion. */ }


    public AuthorizationServerDouble(Path runtimeRoot, String runId, URI tokenEndpoint,
                                     CryptoMaterial material) {
        this(runtimeRoot, runId, tokenEndpoint, material, Clock.systemUTC());
    }

    public AuthorizationServerDouble(Path runtimeRoot, String runId, URI tokenEndpoint,
                                     CryptoMaterial material, Clock assertionClock) {
        this.assertionClock = java.util.Objects.requireNonNull(assertionClock);
        this.runtimeRoot = runtimeRoot;
        this.runId = runId;
        this.tokenEndpoint = tokenEndpoint;
        this.material = material;
        metadataStores = new MetadataStores(runtimeRoot, "authorization-server", null);
        reset();
    }

    @Override
    public synchronized void handle(HttpExchange exchange) throws IOException {
        String scenario = safeHeader(exchange, "X-Experiment-Scenario", "runtime");
        String variant = safeHeader(exchange, "X-Experiment-Variant", "baseline");
        try (TelemetryRecorder telemetry = new TelemetryRecorder(
                runtimeRoot, runId, scenario, variant, "authorization-server")) {
            telemetry.network("consumer-a", "authorization-server", "AS-LISTENER",
                    exchange.getRequestMethod(), "/token", false);
            if (!"POST".equals(exchange.getRequestMethod()) || !"/token".equals(exchange.getRequestURI().getPath())) {
                send(exchange, 404, "application/problem+json",
                        "{\"type\":\"urn:skltp-next:experiment-001:error:not-found\",\"title\":\"Not found\",\"status\":404}");
                return;
            }
            long arrival = System.nanoTime();
            if (fault != DoubleFault.NONE) {
                faultEvent(scenario, variant, "server-arrival", 0, "received");
                if (fault == DoubleFault.UNAVAILABLE) {
                    send(exchange, 503, "application/json", "{}");
                    faultEvent(scenario, variant, "server-completion", System.nanoTime() - arrival, "unavailable");
                    return;
                }
            }
            try {
                Map<String, List<String>> form = parseForm(new String(
                        exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
                if (!List.of("client_credentials").equals(form.get("grant_type"))
                        || form.get("scope") == null
                        || form.get("scope").size() != 1
                        || !Set.of(ExperimentConfig.SCOPE_READ, ExperimentConfig.SCOPE_INSUFFICIENT)
                        .contains(form.get("scope").getFirst())) {
                    telemetry.decision("authorization-server.request", "request_validation", "deny", "invalid-request");
                    send(exchange, 400, "application/problem+json",
                            "{\"type\":\"urn:skltp-next:experiment-001:error:invalid-request\",\"title\":\"Invalid request\",\"status\":400}");
                    return;
                }
                String requestedScope = form.get("scope").getFirst();
                var currentMetadata = new MetadataStores(runtimeRoot, "authorization-server", telemetry);
                try {
                    authenticateAssertion(form, currentMetadata);
                } catch (AssertionRejected rejected) {
                    // Extended observations contain only an allowlisted reason, never claims or credentials.
                    if ("E001-AUTHN-001".equals(scenario)
                            && "extended".equals(exchange.getRequestHeaders().getFirst("X-Experiment-Authn-Observation"))
                            && variant.matches("AUTHN-[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")) {
                        var observation = Map.of("runId", runId, "scenarioId", scenario,
                                "requestRef", variant, "category", rejected.category);
                        JsonSupport.validateResource("experiment-001/schemas/authn-validation-phase-7.schema.json",
                                JsonSupport.MAPPER.valueToTree(observation), "AUTHN validation observation");
                        JsonSupport.appendJsonLine(runtimeRoot.resolve("events/telemetry/authn-validation.jsonl"), observation);
                    }
                    telemetry.decision("authorization-server.client-authentication",
                            "client_authentication", "deny", "invalid-client-or-proof");
                    send(exchange, 401, "application/problem+json",
                            "{\"type\":\"urn:skltp-next:experiment-001:error:invalid-client\",\"title\":\"Invalid client\",\"status\":401}");
                    return;
                }
                telemetry.decision("authorization-server.client-authentication",
                        "client_authentication", "allow", "private-key-jwt-valid");

                if (!currentMetadata.membershipActive(ExperimentConfig.ORGANIZATION_A, "consumer")) {
                    telemetry.decision("authorization-server.membership", "membership_validation", "deny", "consumer-inactive");
                    telemetry.audit("authorization-server.membership", "deny", "consumer-inactive");
                    send(exchange, 403, "application/problem+json",
                            "{\"type\":\"urn:skltp-next:experiment-001:error:inactive-member\",\"title\":\"Inactive member\",\"status\":403}");
                    return;
                }
                String dpopHeader = exchange.getRequestHeaders().getFirst("DPoP");
                JWKThumbprintConfirmation confirmation = null;
                if (dpopHeader != null) {
                    try {
                        SignedJWT proof = SignedJWT.parse(dpopHeader);
                        new CanaryRegistry(runtimeRoot.resolve("private"))
                                .register("dpop_proof", proof.serialize());
                        DPoPTokenRequestVerifier proofVerifier = NimbusDpopGate.tokenVerifier(tokenEndpoint, dpopChecker);
                        confirmation = proofVerifier.verify(
                                new DPoPIssuer(new ClientID(ExperimentConfig.CLIENT_ID)), proof, null, null);
                    } catch (java.text.ParseException | com.nimbusds.oauth2.sdk.dpop.verifiers.InvalidDPoPProofException e) {
                        telemetry.decision("authorization-server.sender-constraint", "sender_constraint", "deny", "invalid-dpop-proof");
                        send(exchange, 401, "application/problem+json",
                                "{\"type\":\"urn:skltp-next:experiment-001:error:invalid-client\",\"title\":\"Invalid client\",\"status\":401}");
                        return;
                    }
                    telemetry.decision("authorization-server.sender-constraint", "sender_constraint",
                            "allow", "dpop-token-proof-valid");
                }

                String token = issueToken(confirmation, requestedScope);
                new CanaryRegistry(runtimeRoot.resolve("private")).register("access_token", token);
                ObjectNode response = JsonSupport.MAPPER.createObjectNode();
                response.put("access_token", token);
                response.put("token_type", confirmation == null ? "Bearer" : "DPoP");
                response.put("expires_in", ExperimentConfig.TOKEN_SECONDS);
                response.put("scope", requestedScope);
                telemetry.decision("authorization-server.token-issuance", "token_issuance",
                        "allow", confirmation == null ? "rfc9068-bearer" : "rfc9068-dpop-bound");
                fault.delayResponse();
                try {
                    send(exchange, 200, "application/json", JsonSupport.compact(response));
                    if (fault == DoubleFault.SLOW)
                        faultEvent(scenario, variant, "server-completion", System.nanoTime() - arrival, "late-response-sent");
                } catch (IOException e) {
                    if (fault != DoubleFault.SLOW) throw e;
                    exchange.close();
                    faultEvent(scenario, variant, "server-completion", System.nanoTime() - arrival, "late-response-disconnected");
                }
            } catch (Exception e) {
                telemetry.decision("authorization-server.internal", "internal_error", "deny", "internal-error");
                send(exchange, 500, "application/problem+json",
                        "{\"type\":\"urn:skltp-next:experiment-001:error:internal\",\"title\":\"Internal error\",\"status\":500}");
            }
        }
    }

    /** Categories identify the actual check which rejected the assertion, never caller labels. */
    private void authenticateAssertion(Map<String, List<String>> form, MetadataStores stores) throws Exception {
        List<String> presented = form.get("client_assertion");
        if (presented == null || presented.size() != 1) throw new AssertionRejected("required-claim");
        final com.nimbusds.jwt.JWT parsed;
        try { parsed = com.nimbusds.jwt.JWTParser.parse(presented.getFirst()); }
        catch (java.text.ParseException e) { throw new AssertionRejected("required-claim"); }
        new CanaryRegistry(runtimeRoot.resolve("private")).register("client_assertion", parsed.serialize());
        if (!JWSAlgorithm.ES256.equals(parsed.getHeader().getAlgorithm()) || !(parsed instanceof SignedJWT signed))
            throw new AssertionRejected("algorithm");
        final JWTClaimsSet claims;
        try { claims = signed.getJWTClaimsSet(); }
        catch (java.text.ParseException e) { throw new AssertionRejected("required-claim"); }
        String id = claims.getJWTID();
        if (id == null || id.isBlank() || claims.getIssuer() == null || claims.getSubject() == null
                || claims.getAudience() == null || claims.getAudience().isEmpty()
                || claims.getExpirationTime() == null)
            throw new AssertionRejected("required-claim");
        if (!ExperimentConfig.CLIENT_ID.equals(claims.getIssuer())
                || !ExperimentConfig.CLIENT_ID.equals(claims.getSubject())
                || !List.of(tokenEndpoint.toString()).equals(claims.getAudience()))
            throw new AssertionRejected("relation");
        Instant now = assertionClock.instant();
        Date expires = claims.getExpirationTime();
        Date notBefore = claims.getNotBeforeTime();
        if (expires.toInstant().isBefore(now.minusSeconds(ASSERTION_CLOCK_SKEW_SECONDS))
                || (notBefore != null && notBefore.toInstant().isAfter(now.plusSeconds(ASSERTION_CLOCK_SKEW_SECONDS))))
            throw new AssertionRejected("time");
        if (assertionReplay.isExpended(id)) throw new AssertionRejected("replay");
        final PrivateKeyJWT authentication;
        try { authentication = PrivateKeyJWT.parse(form); }
        catch (com.nimbusds.oauth2.sdk.ParseException e) { throw new AssertionRejected("required-claim"); }
        try {
            clientAuthenticationVerifier(stores).verify(authentication, Set.<Hint>of(), new Context<>());
        } catch (InvalidClientException e) {
            if (e == InvalidClientException.BAD_JWT_SIGNATURE) throw new AssertionRejected("signature");
            throw new AssertionRejected("unclassified");
        }
        // The handler is synchronized: replay check and commit form a single operation.
        assertionReplay.markAccepted(id, expires.toInstant());
    }

    private static final class AssertionRejected extends Exception {
        private static final long serialVersionUID = 1L;
        private final String category;
        private AssertionRejected(String category) { this.category = category; }
    }

    public synchronized void reset() {
        if (dpopChecker != null) {
            dpopChecker.shutdown();
        }
        dpopChecker = NimbusDpopGate.newChecker();
        assertionReplay = new AssertionReplayRegistry(assertionClock, Duration.ofSeconds(ASSERTION_CLOCK_SKEW_SECONDS));
        fault = DoubleFault.NONE;
    }

    private void faultEvent(String scenario, String variant, String kind, long nanos, String result) {
        PhaseFourEvents.record(runtimeRoot, runId, scenario, variant,
                kind, Map.of("dependency", "authorization-server", "durationMillis", nanos / 1_000_000,
                        "result", result, "fault", fault.name()));
    }

    public String warmUpSecurityLibraries() {
        try {
            Instant now = Instant.now();
            JWTAuthenticationClaimsSet claims = new JWTAuthenticationClaimsSet(
                    new ClientID(ExperimentConfig.CLIENT_ID),
                    List.of(new Audience(tokenEndpoint.toString())),
                    Date.from(now.plusSeconds(ExperimentConfig.ASSERTION_SECONDS)),
                    Date.from(now.minusSeconds(1)), Date.from(now),
                    new JWTID("E001-WARMUP-ASSERTION-" + UUID.randomUUID()));
            PrivateKeyJWT authentication = new PrivateKeyJWT(
                    claims, JWSAlgorithm.ES256,
                    material.clientAuthenticationKey().toPrivateKey(),
                    material.clientAuthenticationKey().getKeyID(), null);
            clientAuthenticationVerifier().verify(authentication, Set.<Hint>of(), new Context<>());

            DefaultDPoPProofFactory proofFactory = new DefaultDPoPProofFactory(
                    material.dpopKey(), JWSAlgorithm.ES256);
            SignedJWT proof = proofFactory.createDPoPJWT(
                    new JWTID("E001-WARMUP-DPOP-" + UUID.randomUUID()),
                    "POST", tokenEndpoint, Date.from(now), null);
            JWKThumbprintConfirmation confirmation = NimbusDpopGate
                    .tokenVerifier(tokenEndpoint, dpopChecker)
                    .verify(new DPoPIssuer(new ClientID(ExperimentConfig.CLIENT_ID)), proof, null, null);
            return issueToken(confirmation, ExperimentConfig.SCOPE_READ);
        } catch (Exception e) {
            throw new IllegalStateException("Authorization security-library warm-up failed", e);
        } finally {
            reset();
        }
    }

    private ClientAuthenticationVerifier<Void> clientAuthenticationVerifier() {
        return clientAuthenticationVerifier(metadataStores);
    }

    private ClientAuthenticationVerifier<Void> clientAuthenticationVerifier(MetadataStores stores) {
        var iam = stores.readAndValidate("iam");
        final com.nimbusds.jose.jwk.ECKey registeredKey;
        try { registeredKey = com.nimbusds.jose.jwk.ECKey.parse(iam.required("clientAuthenticationJwk").toString()); }
        catch (java.text.ParseException e) { throw new IllegalArgumentException("Invalid registered key", e); }
        ClientCredentialsSelector<Void> selector = new ClientCredentialsSelector<>() {
            @Override
            public List<Secret> selectClientSecrets(ClientID clientID, ClientAuthenticationMethod method,
                                                    Context<Void> context) throws InvalidClientException {
                return List.of();
            }

            @Override
            public List<? extends PublicKey> selectPublicKeys(ClientID clientID,
                    ClientAuthenticationMethod method, JWSHeader header, boolean forceRefresh,
                    Context<Void> context) throws InvalidClientException {
                if (!ExperimentConfig.CLIENT_ID.equals(clientID.getValue())
                        || !ClientAuthenticationMethod.PRIVATE_KEY_JWT.equals(method)
                        || !JWSAlgorithm.ES256.equals(header.getAlgorithm())
                        || !registeredKey.getKeyID().equals(header.getKeyID())) {
                    throw InvalidClientException.NO_MATCHING_JWK;
                }
                try {
                    return List.of(registeredKey.toECPublicKey());
                } catch (Exception e) {
                    throw new InvalidClientException("Cannot select client public key");
                }
            }
        };
        ExpendedJTIChecker<Void> replayChecker = new ExpendedJTIChecker<>() {
            @Override
            public boolean isExpended(JWTID jti, ClientID clientId,
                                      ClientAuthenticationMethod method, Context<Void> context) {
                return assertionReplay.isExpended(jti.getValue());
            }

            @Override
            public void markExpended(JWTID jti, Date expiration, ClientID clientId,
                                     ClientAuthenticationMethod method, Context<Void> context) {
                // Nimbus invokes this before our stricter local time checks. The handler
                // commits the identifier after those checks have passed instead.
            }
        };
        return new ClientAuthenticationVerifier<>(selector,
                Set.of(new Audience(tokenEndpoint.toString())), JWTAudienceCheck.STRICT, replayChecker);
    }

    private String issueToken(JWKThumbprintConfirmation confirmation, String scope) throws Exception {
        Instant now = Instant.now();
        String sensitiveMarker = new CanaryRegistry(runtimeRoot.resolve("private"))
                .newValue("sensitive_claim");
        JWTClaimsSet.Builder claims = new JWTClaimsSet.Builder()
                .issuer(tokenEndpoint.resolve("/").toString())
                .subject(ExperimentConfig.CLIENT_ID)
                .audience(ExperimentConfig.AUDIENCE)
                .issueTime(Date.from(now))
                .notBeforeTime(Date.from(now.minusSeconds(1)))
                .expirationTime(Date.from(now.plusSeconds(ExperimentConfig.TOKEN_SECONDS)))
                .jwtID("E001-TOKEN-" + UUID.randomUUID())
                .claim("client_id", ExperimentConfig.CLIENT_ID)
                .claim("scope", scope)
                .claim("synthetic_sensitive_marker", sensitiveMarker);
        if (confirmation != null) {
            Map.Entry<String, net.minidev.json.JSONObject> cnf = confirmation.toJWTClaim();
            claims.claim(cnf.getKey(), cnf.getValue());
        }
        SignedJWT jwt = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.ES256)
                .type(new JOSEObjectType("at+jwt"))
                .keyID(material.authorizationServerSigningKey().getKeyID()).build(), claims.build());
        jwt.sign(new ECDSASigner(material.authorizationServerSigningKey()));
        return jwt.serialize();
    }

    private static Map<String, List<String>> parseForm(String form) {
        Map<String, List<String>> values = new HashMap<>();
        for (String pair : form.split("&")) {
            String[] parts = pair.split("=", 2);
            String key = URLDecoder.decode(parts[0], StandardCharsets.UTF_8);
            String value = parts.length == 2 ? URLDecoder.decode(parts[1], StandardCharsets.UTF_8) : "";
            values.computeIfAbsent(key, _ -> new ArrayList<>()).add(value);
        }
        return values;
    }

    private static String safeHeader(HttpExchange exchange, String name, String fallback) {
        String value = exchange.getRequestHeaders().getFirst(name);
        return value != null && value.matches("[a-zA-Z0-9._-]{1,64}") ? value : fallback;
    }

    private static void send(HttpExchange exchange, int status, String contentType, String body)
            throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", contentType);
        exchange.sendResponseHeaders(status, bytes.length);
        exchange.getResponseBody().write(bytes);
        exchange.close();
    }
}
