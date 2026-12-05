package com.daypulse.sound;

import com.daypulse.core.AppEventBus;
import com.daypulse.core.DayPulseEvent;
import com.daypulse.data.JsonStore;
import com.daypulse.data.Vault;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class PlayerEngineTest {

    @TempDir
    Path tempDir;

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

    private static LocalTrack local(int i) {
        return new LocalTrack("/tmp/track" + i + ".mp3", "Song " + i, "Artist " + i, "", 180_000);
    }

    @Test
    void handlesStateMachinePrev3sRuleThreeErrorsPauseDuckAndFiftyTrackLeakCheck() throws Exception {
        MutableClock clock = new MutableClock(Instant.parse("2026-12-05T12:00:00Z"));
        Vault vault = new Vault(tempDir, new JsonStore(), clock);
        PlayerStateStore store = new PlayerStateStore(vault, new JsonStore());
        AppEventBus bus = new AppEventBus();
        FakeAudioBackend backend = new FakeAudioBackend();

        List<DayPulseEvent.ListeningLogged> logged = new ArrayList<>();
        bus.subscribe(DayPulseEvent.ListeningLogged.class, logged::add);

        PlayerEngine engine = new PlayerEngine(backend, bus, clock, store, Runnable::run, false);
        try {
            Track t1 = local(1);
            Track t2 = local(2);
            Track t3 = local(3);
            engine.playTracks(List.of(t1, t2, t3), 0);

            assertEquals(PlayerState.PLAYING, engine.getState());
            assertTrue(backend.isPlaying());

            // Previous restarts current track if > 3s in
            backend.simulatePosition(4500L);
            engine.previous();
            assertEquals(0L, backend.getCurrentPositionMillis());
            assertEquals(t1, engine.getCurrentTrack().orElseThrow());

            // Previous under 3s from track 2 steps back to track 1
            engine.next();
            assertEquals(t2, engine.getCurrentTrack().orElseThrow());
            backend.simulatePosition(1200L);
            engine.previous();
            assertEquals(t1, engine.getCurrentTrack().orElseThrow());

            // Duck lowers volume and restores after duration
            engine.setVolume(0.8);
            engine.duck(0.25, 220L);
            assertEquals(0.2, backend.getLastVolume(), 0.01);
            Thread.sleep(360L);
            assertEquals(0.8, backend.getLastVolume(), 0.01);

            // Listening time heartbeat publishes at 30s+
            engine.onHeartbeatTick();
            clock.advance(Duration.ofSeconds(35));
            engine.onHeartbeatTick();
            assertEquals(1, logged.size());
            assertEquals(35L, logged.get(0).secondsAdded());

            // 3 consecutive errors stop auto-skipping and remain in ERROR
            backend.simulateError("codec fail 1");
            assertEquals(PlayerState.ERROR, engine.getState());
            engine.next();
            backend.simulateError("codec fail 2");
            backend.simulateError("codec fail 3");
            backend.simulateError("codec fail 4");
            assertEquals(PlayerState.ERROR, engine.getState());

            // 50 track switches dispose every previous MediaPlayer (zero leaks)
            int disposalsBefore = backend.getDisposeCount();
            for (int i = 0; i < 50; i++) {
                engine.playTracks(List.of(local(i)), 0);
            }
            assertEquals(disposalsBefore + 50, backend.getDisposeCount());

            // State persists and restores paused on fresh PlayerEngine
            backend.simulateReady(240_000L, Map.of("title", "Updated Song", "artist", "ID3 Artist"));
            backend.simulatePosition(42_000L);
            engine.pause();
        } finally {
            engine.shutdown();
        }

        FakeAudioBackend restoredBackend = new FakeAudioBackend();
        PlayerEngine restored = new PlayerEngine(
                restoredBackend, new AppEventBus(), clock, store, Runnable::run, false);
        try {
            assertEquals(PlayerState.PAUSED, restored.getState());
            assertEquals(42_000L, restored.getPositionMillis());
            assertEquals("Updated Song", restored.getCurrentTrack().orElseThrow().getTitle());
        } finally {
            restored.shutdown();
        }
    }
}
