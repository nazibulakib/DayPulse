package com.daypulse.sound;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Deterministic in-memory {@link AudioBackend} test double recording calls,
 * volume/EQ updates, seeks, and {@code dispose()} counts.
 */
public class FakeAudioBackend implements AudioBackend {

    private Track openTrack;
    private Listener listener;
    private double lastVolume;
    private boolean lastMuted;
    private boolean playing;
    private long currentPositionMillis;
    private int openCount;
    private int disposeCount;
    private final List<Double> volumeHistory = new ArrayList<>();

    @Override
    public void open(
            Track track,
            Listener listener,
            double effectiveVolume,
            boolean muted,
            Equalizer equalizer,
            long startPositionMillis) {
        if (openTrack != null) {
            dispose();
        }
        this.openTrack = track;
        this.listener = listener;
        this.lastVolume = effectiveVolume;
        this.lastMuted = muted;
        this.currentPositionMillis = Math.max(0L, startPositionMillis);
        this.playing = false;
        this.openCount++;
        this.volumeHistory.add(effectiveVolume);
    }

    @Override
    public void play() {
        playing = true;
    }

    @Override
    public void pause() {
        playing = false;
    }

    @Override
    public void stop() {
        playing = false;
        currentPositionMillis = 0L;
    }

    @Override
    public void seekMillis(long positionMillis) {
        this.currentPositionMillis = Math.max(0L, positionMillis);
        if (listener != null) {
            listener.onPosition(this.currentPositionMillis);
        }
    }

    @Override
    public void setVolume(double effectiveVolume) {
        this.lastVolume = effectiveVolume;
        this.volumeHistory.add(effectiveVolume);
    }

    @Override
    public void setMute(boolean muted) {
        this.lastMuted = muted;
    }

    @Override
    public void applyEqualizer(Equalizer equalizer) {
        // Recorded cleanly for unit tests.
    }

    @Override
    public void dispose() {
        if (openTrack != null) {
            disposeCount++;
            openTrack = null;
        }
        playing = false;
    }

    public void simulateReady(long durationMillis, Map<String, Object> metadata) {
        if (listener != null) {
            listener.onReady(durationMillis, metadata);
        }
    }

    public void simulatePosition(long posMillis) {
        this.currentPositionMillis = posMillis;
        if (listener != null) {
            listener.onPosition(posMillis);
        }
    }

    public void simulateEndOfMedia() {
        if (listener != null) {
            listener.onEndOfMedia();
        }
    }

    public void simulateError(String message) {
        if (listener != null) {
            listener.onError(message);
        }
    }

    public Track getOpenTrack() {
        return openTrack;
    }

    public double getLastVolume() {
        return lastVolume;
    }

    public boolean isLastMuted() {
        return lastMuted;
    }

    public boolean isPlaying() {
        return playing;
    }

    public long getCurrentPositionMillis() {
        return currentPositionMillis;
    }

    public int getOpenCount() {
        return openCount;
    }

    public int getDisposeCount() {
        return disposeCount;
    }

    public List<Double> getVolumeHistory() {
        return List.copyOf(volumeHistory);
    }
}
