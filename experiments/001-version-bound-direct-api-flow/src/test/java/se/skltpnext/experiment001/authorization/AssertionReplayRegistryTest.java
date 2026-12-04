package se.skltpnext.experiment001.authorization;

import org.junit.jupiter.api.Test;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import static org.junit.jupiter.api.Assertions.*;

class AssertionReplayRegistryTest {
    @Test
    void retainsAcceptedIdentifierThroughExpirationAndClockTolerance() {
        Instant start = Instant.parse("2026-12-04T12:00:00Z");
        MutableClock clock = new MutableClock(start);
        var replay = new AssertionReplayRegistry(clock, Duration.ofSeconds(2));
        Instant expiration = start.plusSeconds(30);
        assertFalse(replay.isExpended("synthetic-id"));
        replay.markAccepted("synthetic-id", expiration);
        assertTrue(replay.isExpended("synthetic-id"));
        assertFalse(replay.isExpended("other-id"));
        clock.now = expiration;
        assertTrue(replay.isExpended("synthetic-id"));
        clock.now = expiration.plusSeconds(2);
        assertTrue(replay.isExpended("synthetic-id"));
        clock.now = expiration.plusSeconds(2).plusNanos(1);
        assertFalse(replay.isExpended("synthetic-id"));
    }

    private static final class MutableClock extends Clock {
        private Instant now;
        private MutableClock(Instant now) { this.now = now; }
        @Override public ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(ZoneId zone) { return Clock.fixed(now, zone); }
        @Override public Instant instant() { return now; }
    }
}
