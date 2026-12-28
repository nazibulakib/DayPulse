package com.daypulse.logic;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import com.daypulse.model.FocusPhase;

/**
 * Clock-backed Deep Focus sprint and break state machine supporting 25/50-minute
 * sprints, pause/resume, and automatic break transitions.
 */
public class FocusTimer {

    public static final int SHORT_BREAK_MINUTES = 5;
    public static final int LONG_BREAK_MINUTES = 15;

    public record CompletedEvent(FocusPhase completedPhase, int durationMinutes) {
    }

    private final Clock clock;

    private FocusPhase phase = FocusPhase.IDLE;
    private int configuredSprintMinutes = 25;
    private long totalDurationSeconds = 25 * 60L;
    private long remainingSeconds = 25 * 60L;
    private boolean running = false;
    private Instant lastTickInstant;
    private int completedSprintsCount = 0;

    public FocusTimer(Clock clock) {
        this.clock = clock;
    }

    public FocusPhase getPhase() {
        return phase;
    }

    public int getConfiguredSprintMinutes() {
        return configuredSprintMinutes;
    }

    public long getTotalDurationSeconds() {
        return totalDurationSeconds;
    }

    public long getRemainingSeconds() {
        return remainingSeconds;
    }

    public boolean isRunning() {
        return running;
    }

    public int getCompletedSprintsCount() {
        return completedSprintsCount;
    }

    public double progressFraction() {
        if (totalDurationSeconds <= 0) {
            return 0.0;
        }
        double elapsed = totalDurationSeconds - remainingSeconds;
        return Math.max(0.0, Math.min(1.0, elapsed / totalDurationSeconds));
    }

    public void configureSprintMinutes(int minutes) {
        if (minutes >= 50) {
            this.configuredSprintMinutes = 50;
        } else {
            this.configuredSprintMinutes = 25;
        }
        if (phase == FocusPhase.IDLE) {
            this.totalDurationSeconds = this.configuredSprintMinutes * 60L;
            this.remainingSeconds = this.totalDurationSeconds;
        }
    }

    public void startSprint(int minutes) {
        configureSprintMinutes(minutes);
        this.phase = FocusPhase.FOCUS;
        this.totalDurationSeconds = this.configuredSprintMinutes * 60L;
        this.remainingSeconds = this.totalDurationSeconds;
        this.running = true;
        this.lastTickInstant = clock.instant();
    }

    public void pause() {
        if (!running) {
            return;
        }
        updateElapsed();
        running = false;
        lastTickInstant = null;
    }

    public void resume() {
        if (running || phase == FocusPhase.IDLE) {
            return;
        }
        running = true;
        lastTickInstant = clock.instant();
    }

    public void reset() {
        running = false;
        phase = FocusPhase.IDLE;
        totalDurationSeconds = configuredSprintMinutes * 60L;
        remainingSeconds = totalDurationSeconds;
        lastTickInstant = null;
    }

    public void startBreak(boolean longBreak) {
        int minutes;
        if (longBreak) {
            phase = FocusPhase.LONG_BREAK;
            minutes = LONG_BREAK_MINUTES;
        } else {
            phase = FocusPhase.SHORT_BREAK;
            minutes = SHORT_BREAK_MINUTES;
        }
        totalDurationSeconds = minutes * 60L;
        remainingSeconds = totalDurationSeconds;
        running = true;
        lastTickInstant = clock.instant();
    }

    /**
     * Advances the timer from the injectable {@link Clock} and returns a
     * {@link CompletedEvent} when a sprint or break finishes.
     */
    public CompletedEvent tick() {
        if (!running || phase == FocusPhase.IDLE) {
            return null;
        }
        updateElapsed();
        if (remainingSeconds > 0) {
            return null;
        }

        FocusPhase finished = phase;
        int durationMin = (int) (totalDurationSeconds / 60L);
        if (finished == FocusPhase.FOCUS) {
            completedSprintsCount++;
            boolean longBreak = (completedSprintsCount % 4) == 0;
            startBreak(longBreak);
        } else {
            reset();
        }
        return new CompletedEvent(finished, durationMin);
    }

    private void updateElapsed() {
        if (lastTickInstant == null) {
            lastTickInstant = clock.instant();
            return;
        }
        Instant now = clock.instant();
        long elapsedSec = Duration.between(lastTickInstant, now).getSeconds();
        if (elapsedSec > 0) {
            remainingSeconds = Math.max(0L, remainingSeconds - elapsedSec);
            lastTickInstant = lastTickInstant.plusSeconds(elapsedSec);
        }
    }

    public String formattedRemaining() {
        long mins = remainingSeconds / 60;
        long secs = remainingSeconds % 60;
        return String.format("%02d:%02d", mins, secs);
    }
}
