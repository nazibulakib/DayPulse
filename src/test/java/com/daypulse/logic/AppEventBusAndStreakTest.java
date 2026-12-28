package com.daypulse.logic;

import com.daypulse.io.JsonStore;
import com.daypulse.io.Vault;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;
import com.daypulse.interfaces.DayPulseEvent;
import com.daypulse.model.ThemeMode;
import com.daypulse.model.ThemePreference;

class AppEventBusAndStreakTest {

    @TempDir
    Path tempDir;

    private static final class MutableClock extends Clock {
        private Instant current;

        MutableClock(Instant initial) {
            this.current = initial;
        }

        void plusDays(long days) {
            this.current = this.current.plus(Duration.ofDays(days));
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
    void eventBusIsolatesFailingSubscribersAndSupportsUnsubscribe() throws Exception {
        AppEventBus bus = new AppEventBus();
        AtomicInteger delivered = new AtomicInteger(0);

        bus.subscribe(DayPulseEvent.StudyTaskCompleted.class, e -> {
            throw new RuntimeException("boom");
        });
        AutoCloseable sub = bus.subscribe(DayPulseEvent.StudyTaskCompleted.class, e -> delivered.incrementAndGet());

        bus.publish(new DayPulseEvent.StudyTaskCompleted(Instant.now(), "OOP notes", "Coursework"));
        assertEquals(1, delivered.get());

        sub.close();
        bus.publish(new DayPulseEvent.StudyTaskCompleted(Instant.now(), "Lab 4", "Lab / Coding"));
        assertEquals(1, delivered.get());
    }

    @Test
    void streakTrackerTracksMeaningfulActionsAcrossDaysAndResetsAfterGap() {
        MutableClock clock = new MutableClock(Instant.parse("2026-12-05T09:00:00Z"));
        Vault vault = new Vault(tempDir, new JsonStore(), clock);
        AppEventBus bus = new AppEventBus();
        StreakTracker tracker = new StreakTracker(vault, bus, clock, () -> "UTC");

        // Under 10 minutes listening alone does not grant a streak.
        bus.publish(new DayPulseEvent.ListeningLogged(clock.instant(), 300, "Local"));
        assertEquals(0, tracker.getStreakState().currentStreak());

        // Reaching 10+ minutes (600s) triggers meaningful day credit.
        bus.publish(new DayPulseEvent.ListeningLogged(clock.instant(), 300, "Local"));
        assertEquals(1, tracker.getStreakState().currentStreak());

        // Consecutive day (Day 2) increments streak.
        clock.plusDays(1);
        bus.publish(new DayPulseEvent.FocusSessionCompleted(clock.instant(), 25, "Reading"));
        assertEquals(2, tracker.getStreakState().currentStreak());
        assertEquals(2, tracker.getStreakState().longestStreak());

        // Skipping Day 3 (jumping to Day 4) resets active streak while preserving longest.
        clock.plusDays(2);
        assertEquals(0, tracker.getStreakState().currentStreak());
        assertEquals(2, tracker.getStreakState().longestStreak());

        // Performing an action on Day 4 starts a new streak of 1.
        bus.publish(new DayPulseEvent.RecipeScaled(clock.instant(), "Dal Tadka", 4));
        assertEquals(1, tracker.getStreakState().currentStreak());
        assertEquals(2, tracker.getStreakState().longestStreak());
    }

    @Test
    void themeAutoResolutionAndGreetingsWorkDeterministically() {
        assertEquals(ThemeMode.LIGHT,
                ThemePreference.AUTO.resolve(LocalTime.of(10, 0), LocalTime.of(6, 15), LocalTime.of(17, 15)));
        assertEquals(ThemeMode.DARK,
                ThemePreference.AUTO.resolve(LocalTime.of(20, 0), LocalTime.of(6, 15), LocalTime.of(17, 15)));
        assertEquals("Good morning, Akib", TimeUtil.greetingFor(LocalTime.of(8, 30), "Akib"));
    }
}
