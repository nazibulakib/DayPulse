package com.daypulse.logic;

/**
 * Converts JavaFX {@code AudioSpectrumListener} non-positive decibel magnitudes
 * (ranging from {@code thresholdDb} to {@code 0 dB}) into normalized {@code 0.0..1.0} levels
 * with smooth attack/decay filtering.
 */
public final class SpectrumNormalizer {

    public static final int DEFAULT_BANDS = 64;
    public static final int DEFAULT_THRESHOLD_DB = -72;

    private SpectrumNormalizer() {
    }

    /**
     * Normalizes raw dB magnitudes into {@code [0.0, 1.0]}.
     */
    public static float[] normalize(float[] rawMagnitudesDb, double thresholdDb) {
        if (rawMagnitudesDb == null || rawMagnitudesDb.length == 0) {
            return new float[0];
        }
        double span = Math.max(1.0, -thresholdDb);
        float[] out = new float[rawMagnitudesDb.length];
        for (int i = 0; i < rawMagnitudesDb.length; i++) {
            float db = rawMagnitudesDb[i];
            if (!Float.isFinite(db)) {
                out[i] = 0.0f;
            } else {
                double norm = (db - thresholdDb) / span;
                out[i] = (float) Math.max(0.0, Math.min(1.0, norm));
            }
        }
        return out;
    }

    /**
     * Returns {@code true} when at least one FFT band exceeds {@code minPeak}.
     */
    public static boolean hasEnergy(float[] bands, float minPeak) {
        if (bands == null) {
            return false;
        }
        for (int i = 0; i < bands.length; i++) {
            if (bands[i] >= minPeak) {
                return true;
            }
        }
        return false;
    }

    /**
     * Perceptually boosts subtle audio FFT magnitudes with auto-gain so low-volume
     * live radio streams still show crisp movement across all displayed bands.
     */
    public static void shapeInto(float[] target, float[] rawBands, double playbackGain) {
        if (target == null || target.length == 0) {
            return;
        }
        float peak = 0.0f;
        if (rawBands != null) {
            for (int i = 0; i < rawBands.length; i++) {
                if (rawBands[i] > peak) {
                    peak = rawBands[i];
                }
            }
        }
        double gainBoost = 1.0;
        if (peak > 0.02f) {
            gainBoost = Math.min(4.5, 0.80 / peak);
        }
        double volumeScale = 0.25 + 0.75 * Math.max(0.0, Math.min(1.0, playbackGain));
        for (int i = 0; i < target.length; i++) {
            float raw = 0.0f;
            if (rawBands != null && i < rawBands.length) {
                raw = rawBands[i];
            }
            double curved = Math.pow(Math.max(0.0, raw * gainBoost), 0.75) * volumeScale;
            target[i] = (float) Math.max(0.04, Math.min(1.0, curved));
        }
    }

    /**
     * Smooths {@code target} into {@code previous} in-place using fast attack and calmer decay.
     */
    public static void smoothInto(float[] previous, float[] target, float attack, float decay) {
        int len = Math.min(previous.length, target.length);
        for (int i = 0; i < len; i++) {
            float diff = target[i] - previous[i];
            float alpha = decay;
            if (diff >= 0) {
                alpha = attack;
            }
            previous[i] = Math.max(0f, Math.min(1f, previous[i] + diff * alpha));
        }
    }
}
