package com.daypulse.vitality;

import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

class FocusTimerTest {

    private static final class MutableClock extends Clock {
        private Instant current;

        MutableClock(Instant initial) {
            this.current = initial;
        }

        void advance(Duration d) {
            current = current.plus(d);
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
            return current;
        }
    }

    @Test
    void runsSprintWithPauseResumeAndTransitionsToBreakOnCompletion() {
        MutableClock clock = new MutableClock(Instant.parse("2026-12-05T10:00:00Z"));
        FocusTimer timer = new FocusTimer(clock);

        assertEquals(FocusPhase.IDLE, timer.getPhase());
        timer.startSprint(25);
        assertEquals(FocusPhase.FOCUS, timer.getPhase());
        assertTrue(timer.isRunning());
        assertEquals(25 * 60L, timer.getRemainingSeconds());

        clock.advance(Duration.ofMinutes(10));
        assertTrue(timer.tick().isEmpty());
        assertEquals(15 * 60L, timer.getRemainingSeconds());
        assertEquals("15:00", timer.formattedRemaining());

        // Pause freezes elapsed countdown
        timer.pause();
        clock.advance(Duration.ofMinutes(5));
        assertTrue(timer.tick().isEmpty());
        assertEquals(15 * 60L, timer.getRemainingSeconds());

        // Resume and finish remaining 15 min
        timer.resume();
        clock.advance(Duration.ofMinutes(15));
        Optional<FocusTimer.CompletedEvent> completed = timer.tick();
        assertTrue(completed.isPresent());
        assertEquals(FocusPhase.FOCUS, completed.get().completedPhase());
        assertEquals(25, completed.get().durationMinutes());
        assertEquals(FocusPhase.SHORT_BREAK, timer.getPhase());
        assertEquals(1, timer.getCompletedSprintsCount());

        // Finish break -> returns to IDLE
        clock.advance(Duration.ofMinutes(5));
        Optional<FocusTimer.CompletedEvent> breakDone = timer.tick();
        assertTrue(breakDone.isPresent());
        assertEquals(FocusPhase.SHORT_BREAK, breakDone.get().completedPhase());
        assertEquals(FocusPhase.IDLE, timer.getPhase());
    }
}
