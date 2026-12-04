package se.skltpnext.experiment001.authorization;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.ConcurrentHashMap;

/** Local assertion single-use state, retained through the configured clock tolerance. */
final class AssertionReplayRegistry {
    private final ConcurrentHashMap<String, Instant> expiry = new ConcurrentHashMap<>();
    private final Clock clock;
    private final Duration tolerance;

    AssertionReplayRegistry(Clock clock, Duration tolerance) {
        this.clock = clock;
        this.tolerance = tolerance;
    }

    boolean isExpended(String id) {
        Instant until = expiry.get(id);
        return until != null && !clock.instant().isAfter(until);
    }

    void markAccepted(String id, Instant expiresAt) {
        expiry.put(id, expiresAt.plus(tolerance));
    }
}
