package se.skltpnext.experiment001.cli;

import se.skltpnext.experiment001.dependency.DoubleFault;
import com.sun.net.httpserver.HttpsConfigurator;
import com.sun.net.httpserver.HttpsServer;
import se.skltpnext.experiment001.ExperimentConfig;
import se.skltpnext.experiment001.release.ExperimentRelease;
import se.skltpnext.experiment001.authorization.AuthorizationServerDouble;
import se.skltpnext.experiment001.authorization.CryptoMaterial;
import se.skltpnext.experiment001.authorization.TlsMaterial;
import se.skltpnext.experiment001.evidence.JsonSupport;
import se.skltpnext.experiment001.metadata.MetadataStores;
import se.skltpnext.experiment001.producer.ProducerDouble;
import se.skltpnext.experiment001.telemetry.TelemetryRecorder;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

public final class RuntimeEnvironment {
    private final Path runtimeRoot;
    private final String runId;
    private final java.time.Clock assertionClock;

    public RuntimeEnvironment(Path runtimeRoot, String runId) {
        this(runtimeRoot, runId, java.time.Clock.systemUTC());
    }

    /** Test-only clock injection affects local assertion time and replay checks, not Nimbus time. */
    public RuntimeEnvironment(Path runtimeRoot, String runId, java.time.Clock assertionClock) {
        this.runtimeRoot = runtimeRoot;
        this.runId = runId;
        this.assertionClock = java.util.Objects.requireNonNull(assertionClock);
    }

    public void serve() {
        RunningEnvironment running = start();
        Thread shutdownHook = new Thread(running::close, "experiment-001-shutdown");
        Runtime.getRuntime().addShutdownHook(shutdownHook);
        try {
            new CountDownLatch(1).await();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Experiment environment interrupted", e);
        } finally {
            running.close();
            try {
                Runtime.getRuntime().removeShutdownHook(shutdownHook);
            } catch (IllegalStateException ignored) {
                // JVM shutdown is already in progress and the hook owns cleanup.
            }
        }
    }

    /** Starts the same environment without blocking so integration tests can own its lifecycle. */
    public RunningEnvironment start() {
        ExperimentConfig.requireNoRetryConfiguration();
        HttpsServer authorizationServer = null;
        HttpsServer producerServer = null;
        HttpsServer secondServer = null;
        ExecutorService authorizationExecutor = null;
        ExecutorService producerExecutor = null;
        try {
            CryptoMaterial material = CryptoMaterial.load(runtimeRoot);
            authorizationServer = HttpsServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            producerServer = HttpsServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            secondServer = HttpsServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            URI secondEndpoint = URI.create("https://localhost:" + secondServer.getAddress().getPort());
            URI tokenEndpoint = URI.create("https://localhost:"
                    + authorizationServer.getAddress().getPort() + "/token");
            URI producerEndpoint = URI.create("https://localhost:"
                    + producerServer.getAddress().getPort());

            MetadataStores.writeBaseline(runtimeRoot, tokenEndpoint, producerEndpoint, material);
            var stores = new MetadataStores(runtimeRoot);
            var nextService = stores.nextRevision("service");
            var nextEntry = (com.fasterxml.jackson.databind.node.ObjectNode) nextService.required("entries").get(0);
            nextEntry.put("endpointId", "PRODUCER-ENDPOINT-REV-2");
            nextEntry.put("endpointRevision", 2);
            nextEntry.put("endpointUri", secondEndpoint.toString());
            MetadataStores.writeSigned(runtimeRoot, "service", nextService, material.metadataKey());
            stores.discover();
            AuthorizationServerDouble authorization = new AuthorizationServerDouble(
                    runtimeRoot, runId, tokenEndpoint, material, assertionClock);
            ProducerDouble producer = new ProducerDouble(runtimeRoot, runId, producerEndpoint);
            ProducerDouble secondProducer = new ProducerDouble(runtimeRoot, runId, secondEndpoint, "PRODUCER-ENDPOINT-REV-2");
            String warmUpToken = authorization.warmUpSecurityLibraries();
            producer.warmUpSecurityLibraries(warmUpToken, material.dpopKey());
            producer.warmUpContractValidation();
            secondProducer.warmUpSecurityLibraries(warmUpToken, material.dpopKey());
            secondProducer.warmUpContractValidation();
            try (TelemetryRecorder telemetry = new TelemetryRecorder(
                    runtimeRoot, runId, "runtime-warmup", "baseline", "runtime")) {
                telemetry.warmUpWithoutEvidence();
            }

            authorizationServer.setHttpsConfigurator(new HttpsConfigurator(
                    TlsMaterial.serverContext(runtimeRoot, "as")));
            producerServer.setHttpsConfigurator(new HttpsConfigurator(
                    TlsMaterial.serverContext(runtimeRoot, "producer")));
            secondServer.setHttpsConfigurator(new HttpsConfigurator(TlsMaterial.serverContext(runtimeRoot, "producer")));
            authorizationExecutor = Executors.newFixedThreadPool(2);
            producerExecutor = Executors.newFixedThreadPool(2);
            authorizationServer.setExecutor(authorizationExecutor);
            producerServer.setExecutor(producerExecutor);
            secondServer.setExecutor(producerExecutor);
            secondServer.createContext("/synthetic-records", secondProducer);
            secondServer.createContext("/ready", exchange -> ready(exchange, "producer-rev-2"));
            secondServer.createContext("/__reset", exchange -> { secondProducer.reset(); ready(exchange, "producer-reset"); });
            authorizationServer.createContext("/token", authorization);
            producerServer.createContext("/synthetic-records", producer);
            authorizationServer.createContext("/ready", exchange -> ready(exchange, "authorization-server"));
            producerServer.createContext("/ready", exchange -> ready(exchange, "producer"));
            authorizationServer.createContext("/__reset", exchange -> {
                authorization.reset();
                ready(exchange, "authorization-server-reset");
            });
            producerServer.createContext("/__reset", exchange -> {
                producer.reset();
                ready(exchange, "producer-reset");
            });
            producerServer.createContext("/__policy/deny", exchange -> {
                if (!"POST".equals(exchange.getRequestMethod())) {
                    exchange.sendResponseHeaders(405, -1);
                    exchange.close();
                    return;
                }
                producer.setLocalPolicyDecision(ProducerDouble.LocalPolicyDecision.DENY);
                ready(exchange, "producer-policy-deny");
            });
            authorizationServer.createContext("/__fault/", exchange -> {
                authorization.setFault(faultValue(exchange)); ready(exchange, "authorization-fault-configured");
            });
            producerServer.createContext("/__fault/", exchange -> {
                producer.setFault(faultValue(exchange)); ready(exchange, "producer-fault-configured");
            });
            authorizationServer.createContext("/__drain", exchange -> { authorization.drain(); ready(exchange, "authorization-drained"); });
            producerServer.createContext("/__drain", exchange -> { producer.drain(); ready(exchange, "producer-drained"); });
            authorizationServer.start();
            producerServer.start();
            secondServer.start();

            JsonSupport.writeJson(runtimeRoot.resolve("environment.json"), Map.of(
                    "runId", runId,
                    "pid", ProcessHandle.current().pid(),
                    "status", "ready",
                    "releaseVersion", ExperimentRelease.forRuntime(runtimeRoot).version(),
                    "authorizationServerEndpoint", tokenEndpoint.toString(),
                    "producerEndpoint", producerEndpoint.toString(),
                    "secondProducerEndpoint", secondEndpoint.toString(),
                    "authorizationListenerId", "AS-LISTENER",
                    "producerListenerId", "PRODUCER-ENDPOINT-REV-1"));
            return new RunningEnvironment(authorizationServer, producerServer, secondServer,
                    authorizationExecutor, producerExecutor);
        } catch (Exception e) {
            if (authorizationServer != null) {
                authorizationServer.stop(0);
            }
            if (producerServer != null) {
                producerServer.stop(0);
            }
            if (secondServer != null) secondServer.stop(0);
            if (authorizationExecutor != null) {
                authorizationExecutor.shutdownNow();
            }
            if (producerExecutor != null) {
                producerExecutor.shutdownNow();
            }
            throw new IllegalStateException("Experiment environment failed", e);
        }
    }

    private static DoubleFault faultValue(com.sun.net.httpserver.HttpExchange exchange) {
        if (!"POST".equals(exchange.getRequestMethod())) throw new IllegalArgumentException("Control requires POST");
        return DoubleFault.valueOf(
                exchange.getRequestURI().getPath().substring("/__fault/".length()));
    }

    public static EnvironmentInfo read(Path runtimeRoot) {
        try {
            var node = JsonSupport.MAPPER.readTree(runtimeRoot.resolve("environment.json").toFile());
            return new EnvironmentInfo(
                    node.required("runId").textValue(),
                    node.required("pid").longValue(),
                    URI.create(node.required("authorizationServerEndpoint").textValue()),
                    URI.create(node.required("producerEndpoint").textValue()),
                    URI.create(node.required("secondProducerEndpoint").textValue()),
                    node.required("status").textValue());
        } catch (IOException e) {
            throw new IllegalStateException("Cannot read environment state", e);
        }
    }

    private static void ready(com.sun.net.httpserver.HttpExchange exchange, String component)
            throws IOException {
        byte[] body = ("{\"component\":\"" + component + "\",\"status\":\"ready\"}")
                .getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json");
        exchange.sendResponseHeaders(200, body.length);
        exchange.getResponseBody().write(body);
        exchange.close();
    }

    public record EnvironmentInfo(
            String runId, long pid, URI authorizationServerEndpoint,
            URI producerEndpoint, URI secondProducerEndpoint, String status) {
    }

    public static final class RunningEnvironment implements AutoCloseable {
        private final HttpsServer authorizationServer;
        private final HttpsServer producerServer;
        private final HttpsServer secondServer;
        private final ExecutorService authorizationExecutor;
        private final ExecutorService producerExecutor;
        private final AtomicBoolean closed = new AtomicBoolean();

        private RunningEnvironment(HttpsServer authorizationServer, HttpsServer producerServer, HttpsServer secondServer,
                                   ExecutorService authorizationExecutor,
                                   ExecutorService producerExecutor) {
            this.authorizationServer = authorizationServer;
            this.producerServer = producerServer;
            this.secondServer = secondServer;
            this.authorizationExecutor = authorizationExecutor;
            this.producerExecutor = producerExecutor;
        }

        @Override
        public void close() {
            if (!closed.compareAndSet(false, true)) {
                return;
            }
            authorizationServer.stop(0);
            producerServer.stop(0);
            secondServer.stop(0);
            authorizationExecutor.shutdownNow();
            producerExecutor.shutdownNow();
        }
    }
}
