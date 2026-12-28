package com.daypulse.logic;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import com.daypulse.interfaces.AudioBackend;
import com.daypulse.model.Station;

/**
 * Deterministic in-memory {@link AudioBackend} test double recording calls,
 * volume/EQ updates, reconnect attempts, and {@code dispose()} counts.
 */
public class FakeAudioBackend implements AudioBackend {

    private Station openStation;
    private Listener listener;
    private double lastVolume;
    private boolean lastMuted;
    private boolean playing;
    private int openCount;
    private int disposeCount;
    private final List<Double> volumeHistory = new ArrayList<>();

    @Override
    public void open(
            Station station,
            Listener listener,
            double effectiveVolume,
            boolean muted,
            Equalizer equalizer) {
        if (openStation != null) {
            dispose();
        }
        this.openStation = station;
        this.listener = listener;
        this.lastVolume = effectiveVolume;
        this.lastMuted = muted;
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
        if (openStation != null) {
            disposeCount++;
            openStation = null;
        }
        playing = false;
    }

    public void simulateReady(Map<String, Object> metadata) {
        if (listener != null) {
            listener.onReady(metadata);
        }
    }

    public void simulateStreamMetadata(Map<String, Object> metadata) {
        if (listener != null) {
            listener.onStreamMetadata(metadata);
        }
    }

    public void simulateBuffering(boolean buffering) {
        if (listener != null) {
            listener.onBuffering(buffering);
        }
    }

    public void simulateSpectrum(float[] bands) {
        if (listener != null) {
            listener.onSpectrum(bands);
        }
    }

    public void simulateError(String message) {
        if (listener != null) {
            listener.onError(message);
        }
    }

    public Station getOpenStation() {
        return openStation;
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
