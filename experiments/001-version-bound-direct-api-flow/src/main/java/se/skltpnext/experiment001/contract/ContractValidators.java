package se.skltpnext.experiment001.contract;

import com.github.erosb.kappa.core.model.AuthOption;
import com.github.erosb.kappa.core.validation.ValidationException;
import com.github.erosb.kappa.operation.validator.model.Request;
import com.github.erosb.kappa.operation.validator.model.impl.Body;
import com.github.erosb.kappa.operation.validator.model.impl.DefaultRequest;
import com.github.erosb.kappa.operation.validator.model.impl.DefaultResponse;
import com.github.erosb.kappa.operation.validator.validation.RequestValidator;
import com.github.erosb.kappa.parser.OpenApi3Parser;
import com.github.erosb.kappa.parser.model.v3.OpenApi3;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.parser.OpenAPIV3Parser;
import io.swagger.v3.parser.core.models.ParseOptions;
import io.swagger.v3.parser.core.models.SwaggerParseResult;
import se.skltpnext.experiment001.evidence.JsonSupport;
import se.skltpnext.experiment001.release.ExperimentRelease;

import java.io.IOException;
import java.net.URI;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

public final class ContractValidators {
    public static final String CONTRACT_RESOURCE = ExperimentRelease.CORE.contract();
    private final ExperimentRelease release;
    private final URL contractUrl;
    private final OpenApi3 kappaContract;
    private final RequestValidator kappaValidator;

    public ContractValidators() { this(ExperimentRelease.CORE); }

    public ContractValidators(ExperimentRelease release) {
        this.release = release;
        contractUrl = requiredUrl(release.contract());
        try {
            kappaContract = new OpenApi3Parser().parse(kappaReadableUrl(contractUrl),
                    List.<AuthOption>of(), true);
            kappaValidator = new RequestValidator(kappaContract);
        } catch (Exception e) {
            throw new IllegalStateException("Kappa could not parse the pinned OpenAPI contract", e);
        }
    }

    public String contractVersion() { return release.version(); }

    public static String kappaId() {
        try (var stream = JsonSupport.requiredResource("META-INF/maven/com.github.erosb/kappa/pom.properties")) {
            var properties = new java.util.Properties();
            properties.load(stream);
            return "kappa-" + properties.getProperty("version");
        } catch (IOException e) {
            throw new IllegalStateException("Missing validator metadata", e);
        }
    }

    public StructuralResult validateStructure() {
        ParseOptions options = new ParseOptions();
        options.setResolve(true);
        SwaggerParseResult result = new OpenAPIV3Parser().readContents(readUrl(contractUrl), null, options);
        if (result.getOpenAPI() == null || !result.getMessages().isEmpty()) {
            throw new IllegalArgumentException("Swagger Parser rejected the contract: " + result.getMessages());
        }
        OpenAPI api = result.getOpenAPI();
        if (!"3.1.2".equals(api.getOpenapi())) {
            throw new IllegalArgumentException("OpenAPI version must be exactly 3.1.2");
        }
        // Swagger materialises OAS's implicit "/" default server. The overlay
        // rejects only an authored servers member, because neither value may be
        // used for runtime discovery.
        if (JsonSupport.readResource(release.contract()).has("servers")) {
            throw new IllegalArgumentException("OpenAPI servers must not be a runtime endpoint source");
        }
        if (api.getPaths() == null || api.getPaths().size() != 1
                || api.getPaths().get("/synthetic-records/{recordId}") == null
                || api.getPaths().get("/synthetic-records/{recordId}").getGet() == null) {
            throw new IllegalArgumentException("Contract must contain exactly one GET operation");
        }
        var operation = api.getPaths().get("/synthetic-records/{recordId}").getGet();
        if (!"readSyntheticRecord".equals(operation.getOperationId())) {
            throw new IllegalArgumentException("Stable operationId is required");
        }
        if (!bindVersion(api.getInfo().getVersion()).passed()) {
            throw new IllegalArgumentException("Contract version is not release-bound");
        }
        if (api.getComponents() == null || api.getComponents().getSecuritySchemes() == null
                || !api.getComponents().getSecuritySchemes().containsKey("syntheticOAuth")) {
            throw new IllegalArgumentException("OAuth security scheme is required");
        }
        return new StructuralResult("3.1.2", "2.1.45", "pass");
    }

    public ValidationRecord validateProviderRequest(URI requestUri) {
        return validateRequest("provider", requestUri, true);
    }

    public ValidationRecord validateConsumerRequest(URI requestUri) {
        return validateRequest("consumer", requestUri, true);
    }

    public ValidationRecord validateProviderResponse(String body) {
        return validateResponse("provider", 200, "application/json", body, true);
    }

    public ValidationRecord validateConsumerResponse(String body) {
        return validateResponse("consumer", 200, "application/json", body, true);
    }

    public ValidationRecord validateProviderError(int status, String body) {
        return validateResponse("provider", status, "application/problem+json", body, true);
    }

    public ValidationRecord validateConsumerError(int status, String body) {
        return validateResponse("consumer", status, "application/problem+json", body, true);
    }

    public boolean rejectsInvalidRequest(URI requestUri) {
        return "denied".equals(validateRequest("tool-gate", requestUri, false).result());
    }

    public boolean rejectsInvalidResponse() {
        return "denied".equals(validateResponse("tool-gate", 200, "application/json",
                "{\"recordId\":\"wrong\",\"unexpected\":true}", false).result());
    }

    private ValidationRecord validateRequest(String role, URI requestUri, boolean validFixture) {
        DefaultRequest.Builder builder = new DefaultRequest.Builder(requestUri.toString(), Request.Method.GET);
        if (validFixture) {
            builder.header("Accept", "application/json");
        }
        try {
            kappaValidator.validate(builder.build());
            if (!validFixture) {
                return new ValidationRecord(role, "request", "accepted-negative-fixture");
            }
            return new ValidationRecord(role, "request", "pass");
        } catch (ValidationException e) {
            if (validFixture) {
                throw new IllegalArgumentException(role + " request validation failed", e);
            }
            return new ValidationRecord(role, "request", "denied");
        }
    }

    private ValidationRecord validateResponse(String role, int status, String contentType,
                                                String body, boolean validFixture) {
        var request = new DefaultRequest.Builder(
                "https://localhost/synthetic-records/synthetic-record-001", Request.Method.GET)
                .header("Accept", "application/json")
                .build();
        var response = new DefaultResponse.Builder(status)
                .header("Content-Type", contentType)
                .body(Body.from(body))
                .build();
        try {
            kappaValidator.validate(response, request);
            if (!validFixture) {
                return new ValidationRecord(role, "response", "accepted-negative-fixture");
            }
            return new ValidationRecord(role, "response", "pass");
        } catch (ValidationException e) {
            if (validFixture) {
                throw new IllegalArgumentException(role + " response validation failed", e);
            }
            return new ValidationRecord(role, "response", "denied");
        }
    }

    /** Validates observed HTTP values; a rejection is data, never a token failure. */
    public ValidationRecord observeRequest(String role, URI uri, String accept) {
        return observeRequest(role, uri, accept, null);
    }

    public ValidationRecord observeRequest(String role, URI uri, String accept, String contentType) {
        var builder = new DefaultRequest.Builder(uri.toString(), Request.Method.GET);
        if (contentType != null) builder.header("Content-Type", contentType);
        if (accept != null) builder.header("Accept", accept);
        try {
            kappaValidator.validate(builder.build());
            return new ValidationRecord(role, "request", "pass");
        } catch (ValidationException e) {
            return new ValidationRecord(role, "request", "denied");
        }
    }

    public ValidationRecord observeResponse(String role, int status, String mediaType, String body) {
        var result = validateResponse(role, status, mediaType, body, false);
        return new ValidationRecord(role, "response",
                "accepted-negative-fixture".equals(result.result()) ? "pass" : "denied");
    }

    /** Local documented problem-type lookup, separate from Kappa's HTTP/schema validation. */
    public boolean documentedProblemType(int status, String body) {
        try {
            String type = JsonSupport.MAPPER.readTree(body).path("type").asText();
            if (status == 415) return release == ExperimentRelease.MEDIA
                    && type.equals("urn:skltp-next:experiment-001:error:unsupported-media-type");
            if (status == 406 && type.equals("urn:skltp-next:experiment-001:error:not-acceptable")) return true;
            if (status == 404 && type.equals("urn:skltp-next:experiment-001:error:not-found")) return true;
            for (var oracle : JsonSupport.readResource("experiment-001/profiles/security-errors-phase-2-1.0.0.json").required("errorOracles"))
                if (oracle.path("httpStatus").asInt() == status && oracle.path("problemType").asText().equals(type)) return true;
            return false;
        } catch (java.io.IOException e) { return false; }
    }

    public ValidationRecord bindVersion(String offeredVersion) {
        var selection = new se.skltpnext.experiment001.release.ReleaseValidator().validate(release);
        return new ValidationRecord("binding", "version",
                selection.releaseVersion().equals(offeredVersion) ? "pass" : "denied");
    }

    public static SwaggerGateResult validateSwaggerFixture(URL url, boolean expectedValid) {
        ParseOptions options = new ParseOptions();
        options.setResolve(true);
        SwaggerParseResult result = new OpenAPIV3Parser().readContents(readUrl(url), null, options);
        boolean accepted = result.getOpenAPI() != null && result.getMessages().isEmpty();
        return new SwaggerGateResult(expectedValid, accepted, result.getMessages().size());
    }

    public static URL requiredUrl(String name) {
        URL url = ContractValidators.class.getClassLoader().getResource(name);
        if (url == null) {
            throw new IllegalArgumentException("Missing classpath resource " + name);
        }
        return url;
    }

    private static String readUrl(URL url) {
        try (var input = url.openStream()) {
            return new String(input.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalArgumentException("Cannot read OpenAPI fixture", e);
        }
    }

    private URL kappaReadableUrl(URL source) {
        if (!"jar".equals(source.getProtocol())) {
            return source;
        }
        Path materialized = Path.of("target/experiment-001/tool-runtime",
                Path.of(release.contract()).getFileName().toString());
        try {
            Files.createDirectories(materialized.getParent());
            Files.writeString(materialized, readUrl(source), StandardCharsets.UTF_8);
            return materialized.toAbsolutePath().toUri().toURL();
        } catch (IOException e) {
            throw new IllegalArgumentException("Cannot materialize OpenAPI for Kappa", e);
        }
    }

    public record StructuralResult(String openApiVersion, String swaggerParserVersion, String result) {
    }

    public record ValidationRecord(String role, String phase, String result) {
        public boolean passed() {
            return "pass".equals(result);
        }
    }

    public record SwaggerGateResult(boolean expectedValid, boolean accepted, int messageCount) {
        public boolean passed() {
            return expectedValid == accepted;
        }
    }
}
