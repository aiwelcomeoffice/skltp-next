package se.skltpnext.experiment001.contract;

import com.fasterxml.jackson.databind.ObjectMapper;
import se.skltpnext.experiment001.authorization.NimbusDpopGate;
import se.skltpnext.experiment001.release.ExperimentRelease;

import java.net.URI;

public final class ConformanceGates {
    public GateReport run() { return run(ExperimentRelease.CORE); }

    public GateReport run(ExperimentRelease release) {
        NimbusDpopGate.GateResult nimbus = new NimbusDpopGate().run();
        ContractValidators contracts = new ContractValidators(release);
        var structure = contracts.validateStructure();
        var swaggerPositive = ContractValidators.validateSwaggerFixture(
                ContractValidators.requiredUrl(release.contract()), true);
        var swaggerNegative = ContractValidators.validateSwaggerFixture(
                ContractValidators.requiredUrl(
                        "experiment-001/tool-conformance/invalid-openapi-3.1.2.json"), false);
        URI requestUri = URI.create("https://localhost/synthetic-records/synthetic-record-001");
        boolean kappaPositive = contracts.validateProviderRequest(requestUri).passed()
                && contracts.validateConsumerRequest(requestUri).passed()
                && contracts.validateProviderResponse(
                "{\"recordId\":\"synthetic-record-001\",\"status\":\"available\"}").passed()
                && contracts.validateConsumerResponse(
                "{\"recordId\":\"synthetic-record-001\",\"status\":\"available\"}").passed();
        boolean kappaNegativeRequest = contracts.rejectsInvalidRequest(requestUri);
        boolean kappaNegativeResponse = contracts.rejectsInvalidResponse();
        String jacksonVersion = new ObjectMapper().version().toString();
        boolean jacksonCompatible = "2.23.0".equals(jacksonVersion);
        boolean swaggerPass = "3.1.2".equals(structure.openApiVersion())
                && swaggerPositive.passed() && swaggerNegative.passed();
        se.skltpnext.experiment001.evidence.PhaseFourEvidence.catalog();
        boolean phaseFour = contracts.bindVersion(release.version()).passed() && !contracts.bindVersion("2.0.0").passed();
        for (String role : java.util.List.of("provider", "consumer")) {
            phaseFour &= !contracts.observeRequest(role, URI.create("https://localhost/synthetic-records/invalid-record"), "application/json").passed()
                    && !contracts.observeResponse(role, 418, "application/problem+json", "{\"type\":\"urn:test:error\",\"title\":\"Synthetic error\",\"status\":418}").passed()
                    && !contracts.observeResponse(role, 403, "application/problem+json", "{\"type\":\"urn:test:error\",\"title\":\"Forbidden\",\"status\":403,\"detail\":\"synthetic-internal-marker\"}").passed();
        }
        String problem = """
                {"type":"urn:skltp-next:experiment-001:error:unsupported-media-type","title":"Unsupported Media Type","status":415}
                """;
        boolean mediaGate = contracts.observeResponse("tool-gate", 415, "application/problem+json", problem).passed()
                == (release == ExperimentRelease.MEDIA);
        boolean kappaPass = phaseFour && mediaGate && kappaPositive && kappaNegativeRequest
                && kappaNegativeResponse && jacksonCompatible;
        boolean all = nimbus.passed() && swaggerPass && kappaPass;
        return new GateReport(nimbus, swaggerPass, swaggerPositive.passed(),
                swaggerNegative.passed(), kappaPass, kappaPositive,
                kappaNegativeRequest, kappaNegativeResponse, jacksonVersion,
                all ? "pass" : "inconclusive");
    }

    public record GateReport(
            NimbusDpopGate.GateResult nimbus,
            boolean swaggerParserGate,
            boolean swaggerPositiveAccepted,
            boolean swaggerNegativeRejected,
            boolean kappaGate,
            boolean kappaPositiveAccepted,
            boolean kappaInvalidRequestRejected,
            boolean kappaInvalidResponseRejected,
            String jacksonVersion,
            String status) {
        public boolean passed() {
            return "pass".equals(status);
        }
    }
}
