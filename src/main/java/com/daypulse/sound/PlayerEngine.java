package com.daypulse.sound;

import com.daypulse.core.AppEventBus;
import com.daypulse.core.DayPulseEvent;

import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/**
 * Central audio playback state machine shared by SoundPulse and the shell mini-player.
 * Coordinates {@link AudioBackend}, {@link PlaybackQueue}, {@link Equalizer}, {@link SleepTimer},
 * volume ducking, auto-skip resilience, and listening-time event logging.
 */
public class PlayerEngine {

    public interface Observer {
        void onStateChanged(PlayerState state, Track currentTrack);

        void onProgress(long positionMillis, long durationMillis);

        void onSpectrum(float[] normalizedBands);

        void onStatusMessage(String message);

        default void onArtworkChanged(Track track, Object embeddedImage) {
        }
    }

    private static final long RESTART_THRESHOLD_MS = 3000L;
    private static final int MAX_CONSECUTIVE_ERRORS = 3;
    private static final long ERROR_SKIP_DELAY_MS = 5000L;

    private final AudioBackend backend;
    private final AppEventBus eventBus;
    private final Clock clock;
    private final PlayerStateStore stateStore;
    private final Consumer<Runnable> uiDispatcher;
    private final PlaybackQueue queue = new PlaybackQueue();
    private final Equalizer equalizer = new Equalizer();
    private final SleepTimer sleepTimer;
    private final List<Observer> observers = new CopyOnWriteArrayList<>();

    private final ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "daypulse-player-scheduler");
        t.setDaemon(true);
        return t;
    });

    private PlayerState state = PlayerState.IDLE;
    private double volume = 0.75;
    private boolean muted = false;
    private double duckFactor = 1.0;
    private double sustainFactor = 1.0;
    private long positionMillis = 0L;
    private long durationMillis = -1L;
    private long pendingResumePositionMillis = 0L;
    private int consecutiveFailures = 0;
    private boolean radioRetryAttempted = false;
    private double[] latestSpectrum = new double[SpectrumNormalizer.DEFAULT_BANDS];
    private long accumulatedListeningSeconds = 0L;
    private long lastTickSecondsMark = -1L;
    private volatile Object embeddedArtwork;

    private ScheduledFuture<?> pendingErrorSkip;
    private ScheduledFuture<?> pendingDuckRestore;
    private ScheduledFuture<?> heartbeatTask;
    private RadioBrowserSource radioClickNotifier;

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
        this.sleepTimer = new SleepTimer(clock);

        restorePersistedState();
        if (autoHeartbeat) {
            startHeartbeat();
        }
    }

    public void setRadioClickNotifier(RadioBrowserSource radioSource) {
        this.radioClickNotifier = radioSource;
    }

    public void addObserver(Observer observer) {
        observers.add(observer);
    }

    public void removeObserver(Observer observer) {
        observers.remove(observer);
    }

    public PlaybackQueue getQueue() {
        return queue;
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

    public Optional<Track> getCurrentTrack() {
        return queue.getCurrentTrack();
    }

    public double getVolume() {
        return volume;
    }

    public boolean isMuted() {
        return muted;
    }

    public long getPositionMillis() {
        return positionMillis;
    }

    public long getDurationMillis() {
        return durationMillis;
    }

    public double[] getLatestSpectrumCopy() {
        return latestSpectrum.clone();
    }

    public Object getEmbeddedArtwork() {
        return embeddedArtwork;
    }

    public void playTracks(List<Track> tracks, int startIndex) {
        queue.replaceAll(tracks, startIndex);
        consecutiveFailures = 0;
        openCurrentAndPlay(0L);
    }

    public void playTrackFromQueue(int index) {
        if (queue.selectIndex(index).isPresent()) {
            consecutiveFailures = 0;
            openCurrentAndPlay(0L);
        }
    }

    public void togglePlayPause() {
        if (state == PlayerState.PLAYING || state == PlayerState.BUFFERING || state == PlayerState.LOADING) {
            pause();
            return;
        }
        if (state == PlayerState.PAUSED && queue.getCurrentTrack().isPresent()) {
            resume();
            return;
        }
        if (queue.getCurrentTrack().isPresent()) {
            openCurrentAndPlay(pendingResumePositionMillis);
        }
    }

    public void pause() {
        cancelErrorSkip();
        if (state == PlayerState.PLAYING || state == PlayerState.BUFFERING || state == PlayerState.LOADING) {
            backend.pause();
            setState(PlayerState.PAUSED);
            persistState();
        }
    }

    public void resume() {
        if (queue.getCurrentTrack().isEmpty()) {
            return;
        }
        if (state == PlayerState.PAUSED) {
            backend.play();
            setState(PlayerState.PLAYING);
            persistState();
        } else {
            openCurrentAndPlay(pendingResumePositionMillis);
        }
    }

    public void next() {
        cancelErrorSkip();
        consecutiveFailures = 0;
        if (queue.advanceNext(true).isPresent()) {
            openCurrentAndPlay(0L);
        } else {
            stopPlayback();
        }
    }

    public void previous() {
        cancelErrorSkip();
        Optional<Track> current = queue.getCurrentTrack();
        if (current.isPresent() && current.get().isSeekable() && positionMillis > RESTART_THRESHOLD_MS) {
            seekMillis(0L);
            return;
        }
        consecutiveFailures = 0;
        if (queue.stepPrevious().isPresent()) {
            openCurrentAndPlay(0L);
        }
    }

    public void seekMillis(long targetMs) {
        Optional<Track> current = queue.getCurrentTrack();
        if (current.isEmpty() || !current.get().isSeekable()) {
            return;
        }
        long clamped = Math.max(0L, targetMs);
        this.positionMillis = clamped;
        backend.seekMillis(clamped);
        notifyProgress();
    }

    public void seekRelativeMillis(long deltaMs) {
        seekMillis(positionMillis + deltaMs);
    }

    public void setVolume(double volume) {
        this.volume = Math.max(0.0, Math.min(1.0, volume));
        applyEffectiveVolume();
        persistState();
    }

    public void setMuted(boolean muted) {
        this.muted = muted;
        backend.setMute(muted);
        persistState();
    }

    public void toggleMute() {
        setMuted(!muted);
    }

    public void setShuffle(boolean shuffle) {
        queue.setShuffle(shuffle);
        persistState();
    }

    public void cycleRepeatMode() {
        queue.setRepeatMode(queue.getRepeatMode().next());
        persistState();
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
        notifyMessage(minutes > 0 ? "Sleep timer set for " + minutes + " min" : "Sleep timer off");
    }

    /**
     * Temporarily lowers audio volume by {@code factor} (e.g. 0.35) for {@code millis}
     * during kitchen or focus alerts, then smoothly restores it.
     */
    public void duck(double factor, long millis) {
        cancelDuckRestore();
        this.duckFactor = Math.max(0.1, Math.min(1.0, factor));
        applyEffectiveVolume();
        pendingDuckRestore = scheduler.schedule(() -> uiDispatcher.accept(() -> {
            this.duckFactor = 1.0;
            applyEffectiveVolume();
        }), Math.max(200L, millis), TimeUnit.MILLISECONDS);
    }

    /**
     * Applies sustained volume attenuation (e.g., 0.45 during Vitality breaks) without
     * disturbing transient chime {@link #duck(double, long)} restores.
     */
    public void setSustainedAttenuation(double factor) {
        this.sustainFactor = Math.max(0.1, Math.min(1.0, factor));
        applyEffectiveVolume();
    }

    public double getEffectiveVolume() {
        return computeEffectiveVolume();
    }

    public void retryCurrent() {
        consecutiveFailures = 0;
        radioRetryAttempted = false;
        openCurrentAndPlay(0L);
    }

    public void addToQueue(Track track) {
        queue.addToQueue(track);
        persistState();
    }

    public void playNextInQueue(Track track) {
        queue.playNext(track);
        persistState();
    }

    public void moveQueueItem(int from, int to) {
        queue.move(from, to);
        persistState();
    }

    public void removeQueueItem(int index) {
        boolean removedCurrent = queue.removeAt(index);
        if (removedCurrent) {
            if (queue.getCurrentTrack().isPresent()) {
                openCurrentAndPlay(0L);
            } else {
                stopPlayback();
            }
        } else {
            persistState();
        }
    }

    public void clearQueue() {
        queue.clear();
        stopPlayback();
    }

    public void shutdown() {
        persistState();
        cancelErrorSkip();
        cancelDuckRestore();
        if (heartbeatTask != null) {
            heartbeatTask.cancel(true);
        }
        scheduler.shutdownNow();
        backend.dispose();
    }

    private void openCurrentAndPlay(long startPosMs) {
        cancelErrorSkip();
        Optional<Track> maybeTrack = queue.getCurrentTrack();
        if (maybeTrack.isEmpty()) {
            stopPlayback();
            return;
        }
        Track track = maybeTrack.get();
        this.pendingResumePositionMillis = 0L;
        this.positionMillis = Math.max(0L, startPosMs);
        this.durationMillis = track.getDurationMillis();
        this.radioRetryAttempted = false;
        this.embeddedArtwork = null;
        setState(PlayerState.LOADING);
        notifyProgress();

        backend.open(track, new BackendCallbacks(track), computeEffectiveVolume(), muted, equalizer, startPosMs);
        backend.play();
        setState(PlayerState.PLAYING);

        if (track instanceof RadioStationTrack radio && radioClickNotifier != null) {
            radioClickNotifier.registerClickAsync(radio);
        }
        eventBus.publish(new DayPulseEvent.TrackStarted(
                clock.instant(), track.getTitle(), track.getArtist(), track.getSourceLabel()));
        persistState();
    }

    private void stopPlayback() {
        cancelErrorSkip();
        backend.dispose();
        positionMillis = 0L;
        durationMillis = -1L;
        embeddedArtwork = null;
        setState(PlayerState.IDLE);
        notifyProgress();
        persistState();
    }

    private double computeEffectiveVolume() {
        return Math.max(0.0, Math.min(1.0, volume * duckFactor * sustainFactor * sleepTimer.fadeMultiplier()));
    }

    private void applyEffectiveVolume() {
        backend.setVolume(computeEffectiveVolume());
    }

    private void setState(PlayerState nextState) {
        this.state = nextState;
        Track current = queue.getCurrentTrack().orElse(null);
        eventBus.publish(new DayPulseEvent.PlaybackStateChanged(clock.instant(), nextState.name()));
        for (Observer o : observers) {
            o.onStateChanged(nextState, current);
        }
    }

    private void notifyProgress() {
        for (Observer o : observers) {
            o.onProgress(positionMillis, durationMillis);
        }
    }

    private void notifyMessage(String message) {
        for (Observer o : observers) {
            o.onStatusMessage(message);
        }
    }

    private void startHeartbeat() {
        heartbeatTask = scheduler.scheduleAtFixedRate(() -> uiDispatcher.accept(this::onHeartbeatTick),
                1, 1, TimeUnit.SECONDS);
    }

    public void onHeartbeatTick() {
        if (sleepTimer.isActive()) {
            applyEffectiveVolume();
            if (sleepTimer.isExpired()) {
                sleepTimer.cancel();
                pause();
                applyEffectiveVolume();
                notifyMessage("Sleep timer faded out and paused playback");
            }
        }
        if (state == PlayerState.PLAYING) {
            long nowSec = clock.instant().getEpochSecond();
            if (lastTickSecondsMark >= 0 && nowSec > lastTickSecondsMark) {
                accumulatedListeningSeconds += (nowSec - lastTickSecondsMark);
                if (accumulatedListeningSeconds >= 30) {
                    long delta = accumulatedListeningSeconds;
                    accumulatedListeningSeconds = 0L;
                    String src = queue.getCurrentTrack().map(Track::getSourceLabel).orElse("SoundPulse");
                    eventBus.publish(new DayPulseEvent.ListeningLogged(clock.instant(), delta, src));
                }
            }
            lastTickSecondsMark = nowSec;
        } else {
            lastTickSecondsMark = -1L;
        }
    }

    private void restorePersistedState() {
        if (stateStore == null) {
            return;
        }
        PlayerStateStore.PersistedPlayerState saved = stateStore.load();
        List<Track> tracks = PlayerStateStore.restoreTracks(saved.queue());
        if (!tracks.isEmpty()) {
            queue.replaceAll(tracks, saved.currentIndex());
        }
        queue.setShuffle(saved.shuffle());
        queue.setRepeatMode(saved.repeatMode());
        this.volume = Math.max(0.0, Math.min(1.0, saved.volume()));
        this.muted = saved.muted();
        this.pendingResumePositionMillis = Math.max(0L, saved.positionMillis());
        this.positionMillis = this.pendingResumePositionMillis;
        equalizer.setEnabled(saved.eqEnabled());
        equalizer.setAllGains(saved.eqBands(), saved.eqPreset());
        if (queue.getCurrentTrack().isPresent()) {
            this.durationMillis = queue.getCurrentTrack().get().getDurationMillis();
            this.state = PlayerState.PAUSED;
        }
    }

    private void persistState() {
        if (stateStore == null) {
            return;
        }
        List<PlayerStateStore.TrackEntry> entries = queue.getItems().stream()
                .map(PlayerStateStore.TrackEntry::fromTrack)
                .toList();
        long posToSave = queue.getCurrentTrack().map(t -> t.isSeekable() ? positionMillis : 0L).orElse(0L);
        stateStore.save(new PlayerStateStore.PersistedPlayerState(
                entries,
                queue.getCurrentIndex(),
                posToSave,
                volume,
                muted,
                queue.isShuffle(),
                queue.getRepeatMode(),
                equalizer.isEnabled(),
                equalizer.getPreset(),
                equalizer.getBandGains()));
    }

    private void cancelErrorSkip() {
        if (pendingErrorSkip != null) {
            pendingErrorSkip.cancel(false);
            pendingErrorSkip = null;
        }
    }

    private void cancelDuckRestore() {
        if (pendingDuckRestore != null) {
            pendingDuckRestore.cancel(false);
            pendingDuckRestore = null;
        }
    }

    private final class BackendCallbacks implements AudioBackend.Listener {

        private final Track openedTrack;

        BackendCallbacks(Track openedTrack) {
            this.openedTrack = openedTrack;
        }

        @Override
        public void onReady(long durMs, Map<String, Object> metadata) {
            if (durMs > 0) {
                durationMillis = durMs;
            }
            if (openedTrack instanceof LocalTrack lt && metadata != null && !metadata.isEmpty()) {
                String metaTitle = asString(metadata.get("title"));
                String metaArtist = asString(metadata.get("artist"));
                String metaAlbum = asString(metadata.get("album"));
                Object imageObj = metadata.get("image");
                PlayerEngine.this.embeddedArtwork = imageObj;
                LocalTrack updated = lt.withMetadata(metaTitle, metaArtist, metaAlbum, durMs);
                queue.updateTrackAt(queue.getCurrentIndex(), updated);
                for (Observer o : observers) {
                    o.onStateChanged(state, updated);
                    if (imageObj != null) {
                        o.onArtworkChanged(updated, imageObj);
                    }
                }
            }
            consecutiveFailures = 0;
            notifyProgress();
        }

        @Override
        public void onPosition(long posMs) {
            positionMillis = posMs;
            notifyProgress();
        }

        @Override
        public void onBuffering(boolean buffering) {
            if (buffering && state == PlayerState.PLAYING) {
                setState(PlayerState.BUFFERING);
            } else if (!buffering && state == PlayerState.BUFFERING) {
                setState(PlayerState.PLAYING);
            }
        }

        @Override
        public void onEndOfMedia() {
            if (queue.advanceNext(false).isPresent()) {
                openCurrentAndPlay(0L);
            } else {
                stopPlayback();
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
            if (openedTrack instanceof RadioStationTrack && !radioRetryAttempted) {
                radioRetryAttempted = true;
                notifyMessage("Stream dropped — reconnecting...");
                backend.open(openedTrack, this, computeEffectiveVolume(), muted, equalizer, 0L);
                backend.play();
                return;
            }

            consecutiveFailures++;
            setState(PlayerState.ERROR);
            if (consecutiveFailures >= MAX_CONSECUTIVE_ERRORS) {
                notifyMessage("Paused after 3 stream errors: " + message);
                return;
            }
            notifyMessage("Track error (" + message + ") — skipping in 5s");
            cancelErrorSkip();
            pendingErrorSkip = scheduler.schedule(() -> uiDispatcher.accept(() -> {
                if (state == PlayerState.ERROR) {
                    if (queue.advanceNext(false).isPresent()) {
                        openCurrentAndPlay(0L);
                    } else {
                        stopPlayback();
                    }
                }
            }), ERROR_SKIP_DELAY_MS, TimeUnit.MILLISECONDS);
        }

        private static String asString(Object obj) {
            return obj == null ? null : obj.toString().trim();
        }
    }
}
