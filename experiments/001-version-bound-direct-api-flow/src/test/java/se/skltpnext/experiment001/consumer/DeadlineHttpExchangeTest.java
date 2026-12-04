package se.skltpnext.experiment001.consumer;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import static org.junit.jupiter.api.Assertions.*;

class DeadlineHttpExchangeTest {
    @Test @Timeout(30)
    void oneAttemptPerDeadlineAndRecoveryAfterCancellation() throws Exception {
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        var executor = Executors.newCachedThreadPool();
        var attempts = new AtomicInteger();
        var dropped = new AtomicInteger();
        server.createContext("/drop", exchange -> { dropped.incrementAndGet(); exchange.close(); });
        var interruptArrival = new java.util.concurrent.CountDownLatch(1);
        server.setExecutor(executor);
        server.createContext("/slow", exchange -> {
            attempts.incrementAndGet();
            try {
                Thread.sleep(600);
                exchange.sendResponseHeaders(204, -1);
            } catch (Exception ignored) { }
            finally { exchange.close(); }
        });
        server.createContext("/interrupt", exchange -> {
            interruptArrival.countDown();
            try { Thread.sleep(600); exchange.sendResponseHeaders(204, -1); }
            catch (Exception ignored) { }
            finally { exchange.close(); }
        });
        server.createContext("/fast", exchange -> {
            byte[] body = "ok".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body); exchange.close();
        });
        server.start();
        try {
            var client = HttpClient.newHttpClient();
            var base = URI.create("http://127.0.0.1:" + server.getAddress().getPort());
            var fast = HttpRequest.newBuilder(base.resolve("/fast")).timeout(Duration.ofMillis(300)).GET().build();
            var slow = HttpRequest.newBuilder(base.resolve("/slow")).timeout(Duration.ofMillis(300)).GET().build();
            assertEquals("ok", DeadlineHttpExchange.send(client, fast, System.nanoTime(), TimeUnit.MILLISECONDS.toNanos(300)).body());
            for (int i = 0; i < 3; i++) {
                long start = System.nanoTime();
                assertThrows(HttpTimeoutException.class, () -> DeadlineHttpExchange.send(client, slow, start, TimeUnit.MILLISECONDS.toNanos(300)));
                long elapsed = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start);
                assertTrue(elapsed >= 300 && elapsed <= 350, "measured duration=" + elapsed);
            }
            assertEquals(3, attempts.get(), "one network attempt per call");
            assertEquals("ok", DeadlineHttpExchange.send(client, fast, System.nanoTime(), TimeUnit.MILLISECONDS.toNanos(300)).body());
            var interrupted = new java.util.concurrent.atomic.AtomicReference<Boolean>();
            var interruptRequest = HttpRequest.newBuilder(base.resolve("/interrupt")).timeout(Duration.ofMillis(300)).GET().build();
            Thread worker = new Thread(() -> {
                try {
                    DeadlineHttpExchange.send(client, interruptRequest, System.nanoTime(), TimeUnit.MILLISECONDS.toNanos(300));
                    interrupted.set(false);
                } catch (InterruptedException expected) {
                    interrupted.set(Thread.currentThread().isInterrupted());
                } catch (Exception e) { interrupted.set(false); }
            });
            worker.start();
            assertTrue(interruptArrival.await(2, TimeUnit.SECONDS));
            worker.interrupt(); worker.join(2000);
            assertFalse(worker.isAlive());
            assertEquals(Boolean.TRUE, interrupted.get(), "interrupt must be propagated and retained");
            var wrongTimeout = HttpRequest.newBuilder(base.resolve("/fast")).timeout(Duration.ofMillis(301)).GET().build();
            assertThrows(IllegalArgumentException.class, () -> DeadlineHttpExchange.send(client, wrongTimeout, System.nanoTime(), TimeUnit.MILLISECONDS.toNanos(300)));
            assertTrue(se.skltpnext.experiment001.ExperimentConfig.noRetryProcessConfigured());
            for (String method : java.util.List.of("GET", "POST")) {
                int before = dropped.get();
                var droppedRequest = HttpRequest.newBuilder(base.resolve("/drop")).timeout(Duration.ofMillis(300))
                        .method(method, method.equals("POST") ? HttpRequest.BodyPublishers.ofString("synthetic") : HttpRequest.BodyPublishers.noBody()).build();
                var failure = assertThrows(java.io.IOException.class, () -> DeadlineHttpExchange.send(client, droppedRequest,
                        System.nanoTime(), TimeUnit.MILLISECONDS.toNanos(300)));
                assertFalse(failure instanceof HttpTimeoutException, method);
                assertEquals(before + 1, dropped.get(), method + " must reach server only once");
            }
            try (var unused = new ServerSocket(0)) {
                int port = unused.getLocalPort();
                unused.close();
                var unavailable = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port)).timeout(Duration.ofMillis(300)).GET().build();
                var failure = assertThrows(java.io.IOException.class, () -> DeadlineHttpExchange.send(client, unavailable, System.nanoTime(), TimeUnit.MILLISECONDS.toNanos(300)));
                assertFalse(failure instanceof HttpTimeoutException, "connection failure must not be relabeled timeout");
            }
        } finally { server.stop(0); executor.shutdownNow(); }
    }
}
