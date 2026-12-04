package se.skltpnext.experiment001.consumer;

import java.io.IOException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/** Single HTTP attempt under the phase-four monotonic deadline; no retry is made. */
final class DeadlineHttpExchange {
    private DeadlineHttpExchange() { }

    static HttpResponse<String> send(HttpClient client, HttpRequest original, long startedNanos, long timeoutNanos)
            throws IOException, InterruptedException {
        se.skltpnext.experiment001.ExperimentConfig.requireNoRetryConfiguration();
        if (original.timeout().isEmpty() || original.timeout().orElseThrow().toNanos() != timeoutNanos)
            throw new IllegalArgumentException("Request and deadline timeout differ");
        long deadline = startedNanos + timeoutNanos;
        // The application deadline below replaces HttpRequest's internal timer for this observed attempt.
        var builder = HttpRequest.newBuilder(original.uri()).expectContinue(original.expectContinue());
        original.version().ifPresent(builder::version);
        original.headers().map().forEach((name, values) -> values.forEach(value -> builder.header(name, value)));
        builder.method(original.method(), original.bodyPublisher().orElse(HttpRequest.BodyPublishers.noBody()));
        var exchange = client.sendAsync(builder.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        var timed = exchange.thenApply(response -> new TimedResponse(response, System.nanoTime()));
        try {
            long remaining = deadline - System.nanoTime();
            if (remaining <= 0) throw new TimeoutException();
            var completed = timed.get(remaining, TimeUnit.NANOSECONDS);
            if (completed.completedNanos() > deadline) throw new TimeoutException();
            return completed.response();
        } catch (TimeoutException e) {
            exchange.cancel(true);
            throw new HttpTimeoutException("request deadline exceeded");
        } catch (ExecutionException e) {
            Throwable cause = e.getCause();
            while (cause instanceof java.util.concurrent.CompletionException && cause.getCause() != null)
                cause = cause.getCause();
            if (cause instanceof IOException io) throw io;
            if (cause instanceof RuntimeException runtime) throw runtime;
            throw new IOException("HTTP exchange failed", cause);
        } catch (InterruptedException e) {
            exchange.cancel(true);
            Thread.currentThread().interrupt();
            throw e;
        }
    }

    private record TimedResponse(HttpResponse<String> response, long completedNanos) { }
}
