package com.daypulse.app;

import com.daypulse.core.AppEventBus;
import com.daypulse.core.DailyRecord;
import com.daypulse.core.DayPulseEvent;
import com.daypulse.core.StreakTracker;
import com.daypulse.data.JsonStore;
import com.daypulse.data.Vault;
import com.daypulse.sound.FakeAudioBackend;
import com.daypulse.sound.MoodMapper;
import com.daypulse.sound.MoodProfile;
import com.daypulse.sound.PlayerEngine;
import com.daypulse.sound.PlayerStateStore;
import com.daypulse.sound.Station;
import com.daypulse.sound.WeatherMoodMapper;
import com.daypulse.weather.SkyPhase;
import com.daypulse.weather.WeatherCondition;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.*;

class CrossModuleHooksTest {

    @TempDir
    Path tempDir;

    private static final class MutableClock extends Clock {
        private Instant instant;

        MutableClock(Instant initial) {
            this.instant = initial;
        }

        void plusSeconds(long seconds) {
            this.instant = this.instant.plusSeconds(seconds);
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
            return instant;
        }
    }

    @Test
    void focusMusicAndWeatherMoodChipHooksEmitExpectedRoutingAndProfiles() {
        AppEventBus bus = new AppEventBus();
        MoodMapper mapper = new WeatherMoodMapper();
        Instant now = Instant.parse("2026-12-05T10:00:00Z");

        List<DayPulseEvent.MoodSoundtrackRequested> requests = new ArrayList<>();
        bus.subscribe(DayPulseEvent.MoodSoundtrackRequested.class, requests::add);

        // Hook 1: Morning Pulse Mood Chip -> switches workspace to SoundPulse
        MoodProfile rainMood = mapper.mapMood(WeatherCondition.RAIN, SkyPhase.DAY);
        assertEquals("lofi", rainMood.primaryTag());
        bus.publish(new DayPulseEvent.MoodSoundtrackRequested(now, rainMood, true));

        // Hook 2: Vitality Focus sprint radio -> keeps user on Vitality (optional preset or mood)
        MoodProfile focusMood = new MoodProfile("focus", "Focus Flow", "Matched ambient radio");
        bus.publish(new DayPulseEvent.MoodSoundtrackRequested(now, focusMood, false, 2));

        assertEquals(2, requests.size());
        assertTrue(requests.get(0).switchWorkspace());
        assertEquals(0, requests.get(0).presetSlot());
        assertEquals("lofi", requests.get(0).mood().primaryTag());
        assertFalse(requests.get(1).switchWorkspace());
        assertEquals(2, requests.get(1).presetSlot());
        assertEquals("focus", requests.get(1).mood().primaryTag());
    }

    @Test
    void audioDuckingAndListeningStatsStreakHooksOperateEndToEnd() throws Exception {
        MutableClock clock = new MutableClock(Instant.parse("2026-12-05T12:00:00Z"));
        JsonStore json = new JsonStore();
        Vault vault = new Vault(tempDir, json, clock);
        AppEventBus bus = new AppEventBus();
        StreakTracker streakTracker = new StreakTracker(vault, bus, clock, () -> "UTC");

        FakeAudioBackend backend = new FakeAudioBackend();
        AtomicBoolean schedulerAlive = new AtomicBoolean(true);
        PlayerEngine engine = new PlayerEngine(
                backend,
                bus,
                clock,
                new PlayerStateStore(vault, json),
                Runnable::run,
                false);

        try {
            engine.setVolume(0.8);
            Station focusStation = new Station(
                    "focus-uuid",
                    "SomaFM Groove Salad",
                    "https://ice4.somafm.com/groovesalad-128-mp3",
                    "https://ice4.somafm.com/groovesalad-128-mp3",
                    "",
                    "US",
                    "english",
                    "ambient,chill",
                    "MP3",
                    128,
                    47957,
                    true);
            engine.tune(focusStation);
            backend.simulateReady(java.util.Map.of());
            assertEquals(0.8, engine.getEffectiveVolume(), 1e-6);

            // Hook 3: Sustained break attenuation + transient alert ducking
            engine.setSustainedAttenuation(0.45);
            assertEquals(0.8 * 0.45, engine.getEffectiveVolume(), 1e-6);

            engine.duck(0.35, 250);
            assertEquals(0.8 * 0.45 * 0.35, engine.getEffectiveVolume(), 1e-6);

            Thread.sleep(400);
            assertEquals(0.8 * 0.45, engine.getEffectiveVolume(), 1e-6);
            engine.setSustainedAttenuation(1.0);
            assertEquals(0.8, engine.getEffectiveVolume(), 1e-6);

            // Hook 4: Listening heartbeat updates StreakTracker DailyRecord (station count + minutes + top station)
            engine.onHeartbeatTick();
            for (int step = 0; step < 10; step++) {
                clock.plusSeconds(60);
                engine.onHeartbeatTick();
            }

            DailyRecord today = streakTracker.getTodayRecord();
            assertEquals(600L, today.listeningSeconds());
            assertEquals(1, today.stationsListenedCount());
            assertEquals("SomaFM Groove Salad", today.topStationName());
            assertTrue(today.countsForStreak());
            assertEquals(1, streakTracker.getStreakState().currentStreak());
            schedulerAlive.set(false);
        } finally {
            engine.shutdown();
        }
    }
}
