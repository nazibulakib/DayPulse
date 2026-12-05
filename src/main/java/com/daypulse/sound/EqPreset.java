package com.daypulse.sound;

/**
 * 10-band equalizer presets aligned to JavaFX's standard ISO octave center frequencies
 * (32 Hz to 16 kHz), with gains clamped to {@code [-24.0, +12.0]} dB.
 */
public enum EqPreset {
    FLAT("Flat", new double[]{0, 0, 0, 0, 0, 0, 0, 0, 0, 0}),
    BASS_BOOST("Bass Boost", new double[]{6.5, 5.5, 4.0, 2.0, 0.0, 0.0, 0.5, 1.0, 1.5, 2.0}),
    VOCAL("Vocal Clarity", new double[]{-3.0, -2.0, 0.0, 2.5, 4.5, 5.0, 3.5, 1.5, 0.0, -1.0}),
    LOFI("Lo-fi Warmth", new double[]{3.5, 2.5, 1.5, 1.0, 0.5, -1.5, -3.5, -5.5, -7.0, -9.0}),
    TREBLE("Bright Treble", new double[]{-1.5, -1.0, 0.0, 0.5, 1.0, 2.0, 3.5, 5.0, 6.0, 6.5}),
    CUSTOM("Custom", new double[]{0, 0, 0, 0, 0, 0, 0, 0, 0, 0});

    public static final double[] BAND_CENTER_FREQUENCIES = {
            32, 64, 125, 250, 500, 1000, 2000, 4000, 8000, 16000
    };

    private final String label;
    private final double[] gains;

    EqPreset(String label, double[] gains) {
        this.label = label;
        this.gains = gains;
    }

    public String getLabel() {
        return label;
    }

    public double[] copyGains() {
        return gains.clone();
    }

    @Override
    public String toString() {
        return label;
    }
}
