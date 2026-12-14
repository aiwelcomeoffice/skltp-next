package se.skltpnext.experiment002;

import com.sun.net.httpserver.HttpsConfigurator;
import com.sun.net.httpserver.HttpsServer;
import se.skltpnext.experiment001.ExperimentConfig;
import se.skltpnext.experiment001.authorization.AuthorizationServerDouble;
import se.skltpnext.experiment001.authorization.CryptoMaterial;
import se.skltpnext.experiment001.authorization.TlsMaterial;
import se.skltpnext.experiment001.metadata.MetadataStores;
import se.skltpnext.experiment001.producer.ProducerDouble;
import se.skltpnext.experiment001.telemetry.TelemetryRecorder;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;

/** One HTTPS listener per child JVM. Only the owning test can send control bytes on stdin. */
final class OutageListener implements AutoCloseable {
    private final Path root;
    private final Process process;

    OutageListener(Path root, String role, String run, int port) throws IOException {
        this.root = Files.createDirectory(root);
        process = new ProcessBuilder(Path.of(System.getProperty("java.home"), "bin/java").toString(),
                "-Djdk.httpclient.redirects.retrylimit=1", "-Djdk.httpclient.disableRetryConnect=true",
                "-Djdk.httpclient.enableAllMethodRetry=false", "-cp", System.getProperty("java.class.path"),
                OutageListener.class.getName(), root.toString(), role, run, Integer.toString(port))
                .redirectErrorStream(true).redirectOutput(root.resolve("console.log").toFile()).start();
    }

    URI endpoint() throws Exception {
        await("bound");
        return URI.create("https://localhost:" + Integer.parseInt(Files.readString(root.resolve("port"))));
    }

    void command(char command) throws Exception {
        process.getOutputStream().write(command);
        process.getOutputStream().flush();
        await("done-" + command);
    }

    private void await(String marker) throws Exception {
        long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(15);
        while (process.isAlive() && System.nanoTime() < end) {
            if (Files.exists(root.resolve(marker))) return;
            Thread.sleep(20);
        }
        throw new IllegalStateException("Listener failed before " + marker);
    }

    boolean alive() { return process.isAlive(); }
    long pid() { return process.pid(); }

    void stop() throws Exception {
        if (!alive()) throw new IllegalStateException("Unexpected listener exit");
        process.getOutputStream().close();
        if (!process.waitFor(5, TimeUnit.SECONDS) || process.exitValue() != 0)
            throw new IllegalStateException("Unconfirmed listener shutdown");
    }

    @Override public void close() {
        if (alive()) process.destroyForcibly().onExit().join();
    }

    public static void main(String[] args) {
        try {
            serve(Path.of(args[0]), args[1], args[2], Integer.parseInt(args[3]));
            System.exit(0);
        } catch (Exception failure) {
            System.err.println("Listener failed");
            System.exit(1);
        }
    }

    private static void serve(Path root, String role, String run, int port) throws Exception {
        ExperimentConfig.requireNoRetryConfiguration();
        var server = HttpsServer.create(new InetSocketAddress("127.0.0.1", port), 0);
        int bound = server.getAddress().getPort();
        Files.writeString(root.resolve("port"), Integer.toString(bound));
        Files.createFile(root.resolve("bound"));
        // Metadata can only be signed after both listeners have reserved their ports.
        if (System.in.read() != 's') throw new IllegalStateException("Missing start");
        URI endpoint = URI.create("https://localhost:" + bound);
        server.setHttpsConfigurator(new HttpsConfigurator(TlsMaterial.serverContext(root, role)));
        new MetadataStores(root).discover();
        try (var telemetry = new TelemetryRecorder(root, run, "warmup", "baseline", role)) {
            telemetry.warmUpWithoutEvidence();
        }
        ProducerDouble producer;
        if (role.equals("as")) {
            producer = null;
            server.createContext("/token", new AuthorizationServerDouble(root, run,
                    endpoint.resolve("/token"), CryptoMaterial.load(root)));
        } else {
            producer = new ProducerDouble(root, run, endpoint);
            producer.warmUpContractValidation();
            server.createContext("/synthetic-records", producer);
        }
        server.createContext("/ready", exchange -> {
            exchange.sendResponseHeaders(204, -1);
            exchange.close();
        });
        server.start();
        try {
            Files.createFile(root.resolve("done-s"));
            for (int c; (c = System.in.read()) != -1;) {
                if (producer == null || (c != 'd' && c != 'a')) throw new IllegalArgumentException("Invalid control");
                producer.setLocalPolicyDecision(c == 'd' ? ProducerDouble.LocalPolicyDecision.DENY
                        : ProducerDouble.LocalPolicyDecision.ALLOW);
                Files.createFile(root.resolve("done-" + (char) c));
            }
        } finally {
            server.stop(0);
        }
    }
}
