package com.daypulse.logic;

import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;

import static org.junit.jupiter.api.Assertions.*;

class SleepTimerTest {

    private static final class MutableClock extends Clock {
        private Instant now;

        MutableClock(Instant initial) {
            this.now = initial;
        }

        void advance(Duration d) {
            now = now.plus(d);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }

    @Test
    void fadesVolumeOverLastTwentySecondsAndExpiresAtTarget() {
        MutableClock clock = new MutableClock(Instant.parse("2026-12-05T22:00:00Z"));
        SleepTimer timer = new SleepTimer(clock);

        timer.start(15);
        assertTrue(timer.isActive());
        assertEquals(1.0, timer.fadeMultiplier(), 1e-6);

        clock.advance(Duration.ofMinutes(14).plusSeconds(30)); // 30s remaining
        assertEquals(1.0, timer.fadeMultiplier(), 1e-6);
        assertFalse(timer.isExpired());

        clock.advance(Duration.ofSeconds(20)); // 10s remaining (halfway through 20s fade)
        assertEquals(0.5, timer.fadeMultiplier(), 1e-4);
        assertFalse(timer.isExpired());

        clock.advance(Duration.ofSeconds(10)); // 0s remaining
        assertTrue(timer.isExpired());
        assertEquals(0.0, timer.fadeMultiplier(), 1e-6);
    }
}
