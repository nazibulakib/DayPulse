package com.daypulse.app;

import com.daypulse.core.AppEventBus;
import com.daypulse.core.DailyRecord;
import com.daypulse.core.DayPulseEvent;
import com.daypulse.core.StreakTracker;
import com.daypulse.data.JsonStore;
import com.daypulse.data.Vault;
import com.daypulse.sound.FakeAudioBackend;
import com.daypulse.sound.LocalTrack;
import com.daypulse.sound.MoodMapper;
import com.daypulse.sound.MoodProfile;
import com.daypulse.sound.PlayerEngine;
import com.daypulse.sound.PlayerStateStore;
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

        // Hook 2: Vitality Focus sprint music -> keeps user on Vitality while starting focus music
        MoodProfile focusMood = new MoodProfile("focus", "Focus Flow", "Matched calm music");
        bus.publish(new DayPulseEvent.MoodSoundtrackRequested(now, focusMood, false));

        assertEquals(2, requests.size());
        assertTrue(requests.get(0).switchWorkspace());
        assertEquals("lofi", requests.get(0).mood().primaryTag());
        assertFalse(requests.get(1).switchWorkspace());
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
            engine.playTracks(List.of(new LocalTrack("/tmp/focus.mp3", "Focus Track", "Artist", "EP", 120_000L)), 0);
            assertEquals(0.8, engine.getEffectiveVolume(), 1e-6);

            // Hook 3: Sustained break attenuation + transient alert ducking
            engine.setSustainedAttenuation(0.45);
            assertEquals(0.8 * 0.45, engine.getEffectiveVolume(), 1e-6);

            engine.duck(0.35, 250);
            assertEquals(0.8 * 0.45 * 0.35, engine.getEffectiveVolume(), 1e-6);

            Thread.sleep(400);
            // Transient duck restored, break attenuation stays intact until explicitly cleared
            assertEquals(0.8 * 0.45, engine.getEffectiveVolume(), 1e-6);
            engine.setSustainedAttenuation(1.0);
            assertEquals(0.8, engine.getEffectiveVolume(), 1e-6);

            // Hook 4: Listening heartbeat updates StreakTracker DailyRecord & triggers streak at 600s
            engine.onHeartbeatTick(); // initializes baseline second mark
            for (int step = 0; step < 10; step++) {
                clock.plusSeconds(60);
                engine.onHeartbeatTick();
            }

            DailyRecord today = streakTracker.getTodayRecord();
            assertEquals(600L, today.listeningSeconds());
            assertTrue(today.countsForStreak());
            assertEquals(1, streakTracker.getStreakState().currentStreak());
            schedulerAlive.set(false);
        } finally {
            engine.shutdown();
        }
    }
}
