package com.daypulse.cook;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Real-time / clock-testable runner driving an active {@link TimelineScheduler.KitchenTimelinePlan},
 * advancing elapsed kitchen time cleanly and emitting step boundary alerts without drift.
 */
public class TimelineRunner {

    private final Clock clock;
    private TimelineScheduler.KitchenTimelinePlan plan = TimelineScheduler.buildSynchronizedPlan(List.of());
    private final Set<String> firedKeys = new HashSet<>();

    private boolean running = false;
    private long accumulatedSeconds = 0L;
    private Instant lastResumedAt;

    public TimelineRunner(Clock clock) {
        this.clock = clock;
    }

    public synchronized void setPlan(TimelineScheduler.KitchenTimelinePlan nextPlan) {
        this.plan = nextPlan == null ? TimelineScheduler.buildSynchronizedPlan(List.of()) : nextPlan;
        reset();
    }

    public synchronized TimelineScheduler.KitchenTimelinePlan getPlan() {
        return plan;
    }

    public synchronized boolean isRunning() {
        return running;
    }

    public synchronized void startOrResume() {
        if (plan.isEmpty() || running) {
            return;
        }
        running = true;
        lastResumedAt = clock.instant();
    }

    public synchronized void pause() {
        if (!running) {
            return;
        }
        accumulatedSeconds = currentElapsedSeconds();
        lastResumedAt = null;
        running = false;
    }

    public synchronized void reset() {
        running = false;
        accumulatedSeconds = 0L;
        lastResumedAt = null;
        firedKeys.clear();
    }

    public synchronized void seekSeconds(long seconds) {
        long maxSec = plan.totalDurationMinutes() * 60L;
        accumulatedSeconds = Math.max(0L, Math.min(maxSec, seconds));
        if (running) {
            lastResumedAt = clock.instant();
        }
        firedKeys.clear();
        for (TimelineScheduler.TimelineAlert alert : plan.alerts()) {
            if (alert.triggerMinute() * 60L < accumulatedSeconds) {
                firedKeys.add(alertKey(alert));
            }
        }
    }

    public synchronized long currentElapsedSeconds() {
        long base = accumulatedSeconds;
        if (running && lastResumedAt != null) {
            long delta = Math.max(0L, clock.instant().getEpochSecond() - lastResumedAt.getEpochSecond());
            base += delta;
        }
        long maxSec = plan.totalDurationMinutes() * 60L;
        return maxSec > 0 ? Math.min(maxSec, base) : 0L;
    }

    /**
     * Evaluates elapsed kitchen time, firing any newly reached alerts once and stopping automatically at end.
     */
    public synchronized List<TimelineScheduler.TimelineAlert> tick() {
        if (plan.isEmpty()) {
            return List.of();
        }
        long elapsed = currentElapsedSeconds();
        List<TimelineScheduler.TimelineAlert> newlyFired = new ArrayList<>();
        for (TimelineScheduler.TimelineAlert alert : plan.alerts()) {
            if (alert.triggerMinute() * 60L <= elapsed) {
                String key = alertKey(alert);
                if (firedKeys.add(key)) {
                    newlyFired.add(alert);
                }
            }
        }
        long maxSec = plan.totalDurationMinutes() * 60L;
        if (running && maxSec > 0 && elapsed >= maxSec) {
            accumulatedSeconds = maxSec;
            lastResumedAt = null;
            running = false;
        }
        return List.copyOf(newlyFired);
    }

    public synchronized Optional<TimelineScheduler.TimelineAlert> getNextUpcomingAlert() {
        long elapsed = currentElapsedSeconds();
        return plan.alerts().stream()
                .filter(a -> !firedKeys.contains(alertKey(a)) && a.triggerMinute() * 60L > elapsed)
                .findFirst();
    }

    private static String alertKey(TimelineScheduler.TimelineAlert a) {
        return a.dishId() + ":" + a.stepNumber() + ":" + a.triggerMinute();
    }
}
