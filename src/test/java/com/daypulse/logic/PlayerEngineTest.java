package com.daypulse.logic;

import com.daypulse.interfaces.DayPulseEvent;
import com.daypulse.io.JsonStore;
import com.daypulse.io.Vault;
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
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;
import com.daypulse.io.PlayerStateStore;
import com.daypulse.io.StationVaultStore;
import com.daypulse.model.PlayerState;
import com.daypulse.model.Station;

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

    private static Station station(int i) {
        return new Station(
                "uuid-" + i,
                "Radio " + i,
                "https://stream" + i + ".example.org/live.mp3",
                "https://stream" + i + ".example.org/live.mp3",
                "",
                "BD",
                "bengali",
                "chill,ambient",
                "MP3",
                128,
                100 + i,
                true);
    }

    @Test
    void verifiesReconnectBackoffExhaustionDuckingFiftyDisposalsAndRestartPersistence() throws Exception {
        MutableClock clock = new MutableClock(Instant.parse("2026-12-05T12:00:00Z"));
        Vault vault = new Vault(tempDir, new JsonStore(), clock);
        PlayerStateStore store = new PlayerStateStore(vault, new JsonStore());
        StationVaultStore stationVault = new StationVaultStore(vault);
        AppEventBus bus = new AppEventBus();
        FakeAudioBackend backend = new FakeAudioBackend();

        List<DayPulseEvent.ListeningLogged> logged = new ArrayList<>();
        bus.subscribe(DayPulseEvent.ListeningLogged.class, logged::add);

        PlayerEngine engine = new PlayerEngine(backend, bus, clock, store, Runnable::run, false);
        engine.setStationVaultStore(stationVault);
        engine.setReconnectBackoffMillisForTest(new long[] { 15L, 20L, 25L, 30L, 35L });

        AtomicInteger exhaustedCount = new AtomicInteger();
        engine.addObserver(new PlayerEngine.Observer() {
            @Override
            public void onReconnectExhausted(Station failedStation, String reason) {
                exhaustedCount.incrementAndGet();
            }
        });

        try {
            // Production schedule contract: 1, 2, 4, 8 s up to 5 attempts
            assertArrayEquals(new long[] { 1000L, 2000L, 4000L, 8000L, 8000L },
                    PlayerEngine.RECONNECT_BACKOFF_MILLIS);
            assertEquals(5, PlayerEngine.MAX_RECONNECT_ATTEMPTS);

            Station s1 = station(1);
            engine.tune(s1);
            backend.simulateReady(Map.of("title", "Evening Lo-fi"));
            assertEquals(PlayerState.PLAYING, engine.getState());
            assertEquals("Evening Lo-fi", engine.getStreamTitle());
            assertTrue(backend.isPlaying());

            // Duck lowers volume cleanly and restores
            engine.setVolume(0.8);
            engine.duck(0.25, 220L);
            assertEquals(0.2, backend.getLastVolume(), 0.01);
            Thread.sleep(360L);
            assertEquals(0.8, backend.getLastVolume(), 0.01);

            // Listening heartbeat emits after 30s
            engine.onHeartbeatTick();
            clock.advance(Duration.ofSeconds(35));
            engine.onHeartbeatTick();
            assertEquals(1, logged.size());
            assertEquals(35L, logged.get(0).secondsAdded());
            assertEquals("Radio 1", logged.get(0).sourceLabel());

            // 5 reconnect failures with backoff -> 6th error exhausts retries & moves to ERROR
            int opensBeforeFail = backend.getOpenCount();
            for (int attempt = 0; attempt < 5; attempt++) {
                backend.simulateError("dropped-" + attempt);
                assertEquals(PlayerState.BUFFERING, engine.getState());
                Thread.sleep(65L);
            }
            assertEquals(opensBeforeFail + 5, backend.getOpenCount());
            backend.simulateError("final-drop");
            assertEquals(PlayerState.ERROR, engine.getState());
            assertEquals(1, exhaustedCount.get());

            // 50 station switches dispose prior MediaPlayer every time (zero leaks)
            int disposalsBefore = backend.getDisposeCount();
            for (int i = 0; i < 50; i++) {
                engine.tune(station(i));
            }
            assertEquals(disposalsBefore + 50, backend.getDisposeCount());

            // Last station persists paused on fresh engine restart
            engine.tune(station(42));
            backend.simulateReady(Map.of());
            engine.pause();
        } finally {
            engine.shutdown();
        }

        FakeAudioBackend restoredBackend = new FakeAudioBackend();
        PlayerEngine restored = new PlayerEngine(
                restoredBackend, new AppEventBus(), clock, store, Runnable::run, false);
        try {
            assertEquals(PlayerState.PAUSED, restored.getState());
            assertEquals("Radio 42", restored.getCurrentStation().name());
            assertEquals(0.8, restored.getVolume(), 0.01);
        } finally {
            restored.shutdown();
        }
    }

    @Test
    void volumeObserverNotifiedAndMacAvBackendFallbackAndGain() {
        assertEquals(0.0, MacAvAudioBackend.toPerceptualGain(0.0), 1e-6);
        assertEquals(0.0, MacAvAudioBackend.toPerceptualGain(-0.5), 1e-6);
        assertEquals(1.0, MacAvAudioBackend.toPerceptualGain(1.0), 1e-6);
        assertEquals(1.0, MacAvAudioBackend.toPerceptualGain(1.5), 1e-6);
        double mid = MacAvAudioBackend.toPerceptualGain(0.5);
        assertTrue(mid > 0.1 && mid < 0.5, "Perceptual curve should attenuate midpoint smoothly: " + mid);

        MacAvAudioBackend.ProtocolEvent ready = MacAvAudioBackend.parseProtocolLine("READY 4");
        assertNotNull(ready);
        assertEquals("READY", ready.type());
        assertEquals(4L, ready.generation());
        MacAvAudioBackend.ProtocolEvent meta = MacAvAudioBackend.parseProtocolLine("META 7 Artist - Title");
        assertNotNull(meta);
        assertEquals("Artist - Title", meta.payload());
        assertNull(MacAvAudioBackend.parseProtocolLine("BADLINE"));

        FakeAudioBackend fallback = new FakeAudioBackend();
        MacAvAudioBackend mac = new MacAvAudioBackend(Runnable::run, fallback, "/nonexistent/osascript");
        MutableClock clock = new MutableClock(Instant.parse("2026-12-05T10:00:00Z"));
        PlayerEngine engine = new PlayerEngine(mac, new AppEventBus(), clock, null, Runnable::run, false);
        List<Double> observedVolumes = new ArrayList<>();
        List<Boolean> observedMutes = new ArrayList<>();
        engine.addObserver(new PlayerEngine.Observer() {
            @Override
            public void onVolumeChanged(double volume, boolean muted) {
                observedVolumes.add(volume);
                observedMutes.add(muted);
            }
        });
        try {
            engine.tune(station(1));
            assertEquals(1, fallback.getOpenCount());
            engine.setVolume(0.32);
            assertEquals(0.32, fallback.getLastVolume(), 1e-6);
            assertEquals(List.of(0.32), observedVolumes);
            engine.setMuted(true);
            assertTrue(fallback.isLastMuted());
            assertEquals(List.of(false, true), observedMutes);
        } finally {
            engine.shutdown();
        }
    }
}
