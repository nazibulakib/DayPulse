package com.daypulse.logic;

import com.daypulse.interfaces.DayPulseEvent;

import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import com.daypulse.fetcher.RadioBrowserSource;
import com.daypulse.interfaces.AudioBackend;
import com.daypulse.io.PlayerStateStore;
import com.daypulse.io.StationVaultStore;
import com.daypulse.model.EqPreset;
import com.daypulse.model.PlayerState;
import com.daypulse.model.Station;

/**
 * Radio-only audio state machine coordinating {@link AudioBackend}, {@link Equalizer},
 * {@link SleepTimer}, exponential reconnect backoff ({@code 1, 2, 4, 8 s}, max 5 attempts),
 * volume ducking / sustained break attenuation, listening time tracking, and state persistence.
 */
public class PlayerEngine {

    public interface Observer {
        default void onStateChanged(PlayerState state, Station currentStation) {}

        default void onListeningTick(long sessionListeningSeconds) {}

        default void onSpectrum(float[] normalizedBands) {}

        default void onVolumeChanged(double volume, boolean muted) {}

        default void onStatusMessage(String message) {}

        default void onStreamMetadataChanged(String nowPlayingText) {}

        default void onReconnectExhausted(Station failedStation, String reason) {}
    }

    public static final long[] RECONNECT_BACKOFF_MILLIS = { 1000L, 2000L, 4000L, 8000L, 8000L };
    public static final int MAX_RECONNECT_ATTEMPTS = RECONNECT_BACKOFF_MILLIS.length;

    private final AudioBackend backend;
    private final AppEventBus eventBus;
    private final Clock clock;
    private final PlayerStateStore stateStore;
    private final Consumer<Runnable> uiDispatcher;

    private final Equalizer equalizer = new Equalizer();
    private final SleepTimer sleepTimer;
    private final List<Observer> observers = new CopyOnWriteArrayList<>();
    private final ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor(new java.util.concurrent.ThreadFactory() {
        @Override
        public Thread newThread(Runnable r) {
            Thread t = new Thread(r, "daypulse-radio-engine");
            t.setDaemon(true);
            return t;
        }
    });

    private Station currentStation;
    private PlayerState state = PlayerState.IDLE;
    private double volume = 0.75;
    private boolean muted = false;
    private double duckFactor = 1.0;
    private double sustainFactor = 1.0;
    private int reconnectAttempts = 0;
    private String streamTitle = "";
    private float[] latestSpectrum = new float[SpectrumNormalizer.DEFAULT_BANDS];
    private long sessionListeningSeconds = 0L;
    private long accumulatedListeningSeconds = 0L;
    private long lastTickSecondsMark = -1L;
    private boolean intentionallyPaused = false;

    private long[] reconnectBackoffMillis = RECONNECT_BACKOFF_MILLIS;

    private ScheduledFuture<?> pendingReconnect;
    private ScheduledFuture<?> pendingDuckRestore;
    private ScheduledFuture<?> pendingPersist;
    private ScheduledFuture<?> heartbeatTask;
    private RadioBrowserSource radioClickNotifier;
    private StationVaultStore stationVaultStore;
    private final boolean asyncPersistence;

    public PlayerEngine(
            AudioBackend backend,
            AppEventBus eventBus,
            Clock clock,
            PlayerStateStore stateStore,
            Consumer<Runnable> uiDispatcher) {
        this(backend, eventBus, clock, stateStore, uiDispatcher, true);
    }

    public PlayerEngine(
            AudioBackend backend,
            AppEventBus eventBus,
            Clock clock,
            PlayerStateStore stateStore,
            Consumer<Runnable> uiDispatcher,
            boolean autoHeartbeat) {
        this.backend = backend;
        this.eventBus = eventBus;
        this.clock = clock;
        this.stateStore = stateStore;
        this.uiDispatcher = uiDispatcher;
        this.asyncPersistence = autoHeartbeat;
        this.sleepTimer = new SleepTimer(clock);

        restorePersistedState();
        if (autoHeartbeat) {
            startHeartbeat();
        }
    }

    public void setRadioClickNotifier(RadioBrowserSource radioSource) {
        this.radioClickNotifier = radioSource;
    }

    public void setStationVaultStore(StationVaultStore store) {
        this.stationVaultStore = store;
    }

    public void addObserver(Observer observer) {
        observers.add(observer);
    }

    public void removeObserver(Observer observer) {
        observers.remove(observer);
    }

    public Equalizer getEqualizer() {
        return equalizer;
    }

    public SleepTimer getSleepTimer() {
        return sleepTimer;
    }

    public PlayerState getState() {
        return state;
    }

    public Station getCurrentStation() {
        return currentStation;
    }

    public Station getCurrentStationOrNull() {
        return currentStation;
    }

    public double getVolume() {
        return volume;
    }

    public boolean isMuted() {
        return muted;
    }

    public String getStreamTitle() {
        return streamTitle;
    }

    public long getSessionListeningSeconds() {
        return sessionListeningSeconds;
    }

    public int getReconnectAttempts() {
        return reconnectAttempts;
    }

    /**
     * Tunes immediately into a live radio {@link Station}.
     */
    public void tune(Station station) {
        if (station == null || station.effectiveStreamUrl().isBlank()) {
            return;
        }
        cancelReconnect();
        boolean stationChanged = currentStation == null || !currentStation.canonicalStreamKey().equals(station.canonicalStreamKey());
        this.currentStation = station;
        this.reconnectAttempts = 0;
        this.streamTitle = "";
        this.intentionallyPaused = false;
        if (stationChanged) {
            this.sessionListeningSeconds = 0L;
        }
        if (stationVaultStore != null) {
            if (asyncPersistence && !scheduler.isShutdown()) {
                final Station snap = station;
                scheduler.execute(new Runnable() {
                    @Override
                    public void run() {
                        stationVaultStore.recordHistory(snap);
                    }
                });
            } else {
                stationVaultStore.recordHistory(station);
            }
        }
        openCurrentAndPlay(true);
    }

    public void togglePlayPause() {
        if (state == PlayerState.PLAYING || state == PlayerState.BUFFERING || state == PlayerState.LOADING) {
            pause();
        } else if (currentStation != null) {
            resume();
        }
    }

    public void pause() {
        cancelReconnect();
        this.intentionallyPaused = true;
        if (state == PlayerState.PLAYING || state == PlayerState.BUFFERING || state == PlayerState.LOADING) {
            backend.pause();
            setState(PlayerState.PAUSED);
            persistState();
        }
    }

    public void resume() {
        if (currentStation == null) {
            return;
        }
        this.intentionallyPaused = false;
        if (state == PlayerState.PAUSED) {
            backend.play();
            setState(PlayerState.PLAYING);
            persistState();
        } else {
            reconnectAttempts = 0;
            openCurrentAndPlay(true);
        }
    }

    public void retryCurrent() {
        if (currentStation == null) {
            return;
        }
        cancelReconnect();
        reconnectAttempts = 0;
        intentionallyPaused = false;
        openCurrentAndPlay(true);
    }

    public void stop() {
        cancelReconnect();
        intentionallyPaused = true;
        backend.dispose();
        streamTitle = "";
        sessionListeningSeconds = 0L;
        if (currentStation == null) {
            setState(PlayerState.IDLE);
        } else {
            setState(PlayerState.PAUSED);
        }
        notifyMetadata("");
        persistState();
    }

    public void setVolume(double volume) {
        this.volume = Math.max(0.0, Math.min(1.0, volume));
        applyEffectiveVolume();
        for (Observer o : observers) {
            o.onVolumeChanged(this.volume, this.muted);
        }
        persistState();
    }

    public void setMuted(boolean muted) {
        this.muted = muted;
        backend.setMute(muted);
        for (Observer o : observers) {
            o.onVolumeChanged(this.volume, this.muted);
        }
        persistState();
    }

    public void toggleMute() {
        setMuted(!muted);
    }

    public void applyEqualizerPreset(EqPreset preset) {
        equalizer.applyPreset(preset);
        backend.applyEqualizer(equalizer);
        persistState();
    }

    public void setEqualizerEnabled(boolean enabled) {
        equalizer.setEnabled(enabled);
        backend.applyEqualizer(equalizer);
        persistState();
    }

    public void setEqualizerBand(int index, double gainDb) {
        equalizer.setBandGain(index, gainDb);
        backend.applyEqualizer(equalizer);
        persistState();
    }

    public void startSleepTimer(int minutes) {
        sleepTimer.start(minutes);
        applyEffectiveVolume();
        if (minutes > 0) {
            notifyMessage("Sleep timer set for " + minutes + " min");
        } else {
            notifyMessage("Sleep timer off");
        }
    }

    /**
     * Temporarily lowers live audio volume by {@code factor} for {@code millis} during alerts.
     */
    public void duck(double factor, long millis) {
        cancelDuckRestore();
        this.duckFactor = Math.max(0.1, Math.min(1.0, factor));
        applyEffectiveVolume();
        pendingDuckRestore = scheduler.schedule(new Runnable() {
            @Override
            public void run() {
                uiDispatcher.accept(new Runnable() {
                    @Override
                    public void run() {
                        duckFactor = 1.0;
                        applyEffectiveVolume();
                    }
                });
            }
        }, Math.max(200L, millis), TimeUnit.MILLISECONDS);
    }

    /**
     * Applies sustained volume attenuation (e.g., during focus breaks).
     */
    public void setSustainedAttenuation(double factor) {
        this.sustainFactor = Math.max(0.1, Math.min(1.0, factor));
        applyEffectiveVolume();
    }

    public double getEffectiveVolume() {
        return computeEffectiveVolume();
    }

    public void shutdown() {
        cancelPersist();
        persistStateImmediate();
        cancelReconnect();
        cancelDuckRestore();
        if (heartbeatTask != null) {
            heartbeatTask.cancel(true);
        }
        scheduler.shutdownNow();
        backend.dispose();
    }

    public void onHeartbeatTick() {
        if (sleepTimer.isActive()) {
            applyEffectiveVolume();
            if (sleepTimer.isExpired()) {
                sleepTimer.cancel();
                pause();
                applyEffectiveVolume();
                notifyMessage("Sleep timer faded out and paused radio");
            }
        }
        if (state == PlayerState.PLAYING && currentStation != null) {
            long nowSec = clock.instant().getEpochSecond();
            if (lastTickSecondsMark >= 0 && nowSec > lastTickSecondsMark) {
                long deltaSec = nowSec - lastTickSecondsMark;
                sessionListeningSeconds += deltaSec;
                accumulatedListeningSeconds += deltaSec;
                for (Observer o : observers) {
                    o.onListeningTick(sessionListeningSeconds);
                }
                if (accumulatedListeningSeconds >= 30) {
                    long reportSec = accumulatedListeningSeconds;
                    accumulatedListeningSeconds = 0L;
                    eventBus.publish(new DayPulseEvent.ListeningLogged(
                            clock.instant(), reportSec, currentStation.name()));
                }
            }
            lastTickSecondsMark = nowSec;
        } else {
            lastTickSecondsMark = -1L;
        }
    }

    private void openCurrentAndPlay(boolean notifyClickAndEvent) {
        if (currentStation == null) {
            return;
        }
        setState(PlayerState.LOADING);
        notifyMetadata("");

        backend.open(currentStation, new BackendCallbacks(currentStation),
                computeEffectiveVolume(), muted, equalizer);
        backend.play();
        setState(PlayerState.BUFFERING);

        if (notifyClickAndEvent) {
            if (radioClickNotifier != null) {
                radioClickNotifier.registerClickAsync(currentStation);
            }
            eventBus.publish(new DayPulseEvent.StationTuned(clock.instant(), currentStation));
            persistState();
        }
    }

    private double computeEffectiveVolume() {
        return Math.max(0.0, Math.min(1.0, volume * duckFactor * sustainFactor * sleepTimer.fadeMultiplier()));
    }

    private void applyEffectiveVolume() {
        backend.setVolume(computeEffectiveVolume());
    }

    private void setState(PlayerState nextState) {
        this.state = nextState;
        eventBus.publish(new DayPulseEvent.PlaybackStateChanged(clock.instant(), nextState.name()));
        for (Observer o : observers) {
            o.onStateChanged(nextState, currentStation);
        }
    }

    private void notifyMessage(String message) {
        for (Observer o : observers) {
            o.onStatusMessage(message);
        }
    }

    private void notifyMetadata(String title) {
        if (title == null) {
            this.streamTitle = "";
        } else {
            this.streamTitle = title.trim();
        }
        for (Observer o : observers) {
            o.onStreamMetadataChanged(this.streamTitle);
        }
    }

    private void startHeartbeat() {
        heartbeatTask = scheduler.scheduleAtFixedRate(new Runnable() {
            @Override
            public void run() {
                uiDispatcher.accept(new Runnable() {
                    @Override
                    public void run() {
                        onHeartbeatTick();
                    }
                });
            }
        }, 1, 1, TimeUnit.SECONDS);
    }

    private void restorePersistedState() {
        if (stateStore == null) {
            return;
        }
        PlayerStateStore.PersistedPlayerState saved = stateStore.load();
        this.volume = Math.max(0.0, Math.min(1.0, saved.volume()));
        this.muted = saved.muted();
        equalizer.setEnabled(saved.eqEnabled());
        equalizer.setAllGains(saved.eqBands(), saved.eqPreset());
        if (saved.lastStation() != null && !saved.lastStation().effectiveStreamUrl().isBlank()) {
            this.currentStation = saved.lastStation();
            this.state = PlayerState.PAUSED;
        }
    }

    private void persistState() {
        if (stateStore == null) {
            return;
        }
        if (!asyncPersistence || scheduler.isShutdown()) {
            persistStateImmediate();
            return;
        }
        cancelPersist();
        pendingPersist = scheduler.schedule(new Runnable() {
            @Override
            public void run() {
                persistStateImmediate();
            }
        }, 250L, TimeUnit.MILLISECONDS);
    }

    private void persistStateImmediate() {
        if (stateStore == null) {
            return;
        }
        stateStore.save(new PlayerStateStore.PersistedPlayerState(
                currentStation,
                volume,
                muted,
                equalizer.isEnabled(),
                equalizer.getPreset(),
                equalizer.getBandGains()));
    }

    private void cancelPersist() {
        if (pendingPersist != null) {
            pendingPersist.cancel(false);
            pendingPersist = null;
        }
    }

    private void cancelReconnect() {
        if (pendingReconnect != null) {
            pendingReconnect.cancel(false);
            pendingReconnect = null;
        }
    }

    private void cancelDuckRestore() {
        if (pendingDuckRestore != null) {
            pendingDuckRestore.cancel(false);
            pendingDuckRestore = null;
        }
    }

    private final class BackendCallbacks implements AudioBackend.Listener {

        private final Station boundStation;

        BackendCallbacks(Station boundStation) {
            this.boundStation = boundStation;
        }

        @Override
        public void onReady(Map<String, Object> metadata) {
            if (currentStation == null || boundStation != currentStation || intentionallyPaused) {
                return;
            }
            reconnectAttempts = 0;
            setState(PlayerState.PLAYING);
            extractTitle(metadata);
        }

        @Override
        public void onStreamMetadata(Map<String, Object> metadata) {
            if (currentStation != null && boundStation == currentStation) {
                extractTitle(metadata);
            }
        }

        @Override
        public void onBuffering(boolean buffering) {
            if (currentStation == null || boundStation != currentStation || intentionallyPaused) {
                return;
            }
            if (buffering && (state == PlayerState.PLAYING || state == PlayerState.LOADING)) {
                setState(PlayerState.BUFFERING);
            } else if (!buffering && (state == PlayerState.BUFFERING || state == PlayerState.LOADING)) {
                reconnectAttempts = 0;
                setState(PlayerState.PLAYING);
            }
        }

        @Override
        public void onSpectrum(float[] normalizedBands) {
            for (int i = 0; i < Math.min(latestSpectrum.length, normalizedBands.length); i++) {
                latestSpectrum[i] = normalizedBands[i];
            }
            for (Observer o : observers) {
                o.onSpectrum(normalizedBands);
            }
        }

        @Override
        public void onError(String message) {
            if (currentStation == null || boundStation != currentStation || intentionallyPaused) {
                return;
            }
            handleReconnectFailure(boundStation, message);
        }

        private void extractTitle(Map<String, Object> metadata) {
            if (metadata == null || metadata.isEmpty()) {
                return;
            }
            String title = asString(metadata.get("title"));
            String artist = asString(metadata.get("artist"));
            String combined = "";
            if (!artist.isBlank() && !title.isBlank()) {
                combined = artist + " — " + title;
            } else if (!title.isBlank()) {
                combined = title;
            }
            if (!combined.isBlank() && !combined.equals(streamTitle)) {
                notifyMetadata(combined);
            }
        }

        private String asString(Object v) {
            if (v == null) {
                return "";
            }
            return v.toString().trim();
        }
    }

    void setReconnectBackoffMillisForTest(long[] backoffMillis) {
        if (backoffMillis != null && backoffMillis.length > 0) {
            this.reconnectBackoffMillis = backoffMillis;
        } else {
            this.reconnectBackoffMillis = RECONNECT_BACKOFF_MILLIS;
        }
    }

    /**
     * Exposed package-internally/test-driven helper scheduling exponential reconnect attempts
     * ({@code 1s, 2s, 4s, 8s}, capped at 5 attempts).
     */
    void handleReconnectFailure(Station failedStation, String message) {
        if (reconnectAttempts >= reconnectBackoffMillis.length) {
            setState(PlayerState.ERROR);
            String reason = "Could not reconnect after " + reconnectBackoffMillis.length + " attempts (" + message + ")";
            notifyMessage(reason);
            for (Observer o : observers) {
                o.onReconnectExhausted(failedStation, reason);
            }
            return;
        }
        long delayMs = reconnectBackoffMillis[reconnectAttempts];
        reconnectAttempts++;
        int attemptNum = reconnectAttempts;
        setState(PlayerState.BUFFERING);
        notifyMessage("Stream interrupted — reconnecting in " + Math.max(1L, delayMs / 1000L) + "s (attempt "
                + attemptNum + "/" + reconnectBackoffMillis.length + ")...");
        cancelReconnect();
        pendingReconnect = scheduler.schedule(new Runnable() {
            @Override
            public void run() {
                uiDispatcher.accept(new Runnable() {
                    @Override
                    public void run() {
                        if (currentStation != null && !intentionallyPaused && state != PlayerState.IDLE) {
                            openCurrentAndPlay(false);
                        }
                    }
                });
            }
        }, delayMs, TimeUnit.MILLISECONDS);
    }
}
