package com.daypulse.interfaces;

import java.util.Map;
import com.daypulse.logic.Equalizer;
import com.daypulse.model.Station;

/**
 * Abstraction over low-level live-radio audio playback so {@link PlayerEngine} works with
 * both JavaFX {@code MediaPlayer} and deterministic unit-test doubles without real audio hardware.
 */
public interface AudioBackend {

    interface Listener {
        void onReady(Map<String, Object> metadata);

        void onStreamMetadata(Map<String, Object> metadata);

        void onBuffering(boolean buffering);

        void onSpectrum(float[] normalizedBands);

        void onError(String message);
    }

    void open(
            Station station,
            Listener listener,
            double effectiveVolume,
            boolean muted,
            Equalizer equalizer);

    void play();

    void pause();

    void stop();

    void setVolume(double effectiveVolume);

    void setMute(boolean muted);

    void applyEqualizer(Equalizer equalizer);

    void dispose();
}
