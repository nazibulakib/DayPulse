package com.daypulse.sound;

import java.util.Map;

/**
 * Abstraction over the audio playback engine so {@link PlayerEngine} stays decoupled
 * from JavaFX {@code MediaPlayer} and can be unit-tested deterministically.
 */
public interface AudioBackend {

    interface Listener {
        void onReady(long durationMillis, Map<String, Object> metadata);

        void onPosition(long positionMillis);

        void onBuffering(boolean buffering);

        void onEndOfMedia();

        void onSpectrum(float[] normalizedBands);

        void onError(String message);
    }

    void open(
            Track track,
            Listener listener,
            double effectiveVolume,
            boolean muted,
            Equalizer equalizer,
            long startPositionMillis);

    void play();

    void pause();

    void stop();

    void seekMillis(long positionMillis);

    void setVolume(double effectiveVolume);

    void setMute(boolean muted);

    void applyEqualizer(Equalizer equalizer);

    void dispose();
}
