package com.daypulse.sound;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

/**
 * Clock-driven audio sleep timer (15 / 30 / 45 / 60 min) with a smooth
 * linear volume fade-out over the final 20 seconds.
 */
public class SleepTimer {

    public static final long FADE_WINDOW_SECONDS = 20L;

    private final Clock clock;
    private Instant endsAt;
    private int durationMinutes = 0;

    public SleepTimer(Clock clock) {
        this.clock = clock;
    }

    public boolean isActive() {
        return endsAt != null;
    }

    public int getDurationMinutes() {
        return durationMinutes;
    }

    public void start(int minutes) {
        if (minutes <= 0) {
            cancel();
            return;
        }
        this.durationMinutes = minutes;
        this.endsAt = clock.instant().plus(Duration.ofMinutes(minutes));
    }

    public void cancel() {
        this.endsAt = null;
        this.durationMinutes = 0;
    }

    public long remainingSeconds() {
        if (endsAt == null) {
            return 0L;
        }
        long secs = Duration.between(clock.instant(), endsAt).getSeconds();
        return Math.max(0L, secs);
    }

    public boolean isExpired() {
        return endsAt != null && !clock.instant().isBefore(endsAt);
    }

    /**
     * Returns {@code 1.0} until the last 20 seconds, then fades linearly down to {@code 0.0}.
     */
    public double fadeMultiplier() {
        if (endsAt == null) {
            return 1.0;
        }
        double remMillis = Duration.between(clock.instant(), endsAt).toMillis();
        if (remMillis <= 0.0) {
            return 0.0;
        }
        double fadeWindowMillis = FADE_WINDOW_SECONDS * 1000.0;
        if (remMillis >= fadeWindowMillis) {
            return 1.0;
        }
        return Math.max(0.0, Math.min(1.0, remMillis / fadeWindowMillis));
    }
}
