package com.daypulse.sound;

/**
 * Converts JavaFX {@code AudioSpectrumListener} non-positive decibel magnitudes
 * (ranging from {@code thresholdDb} to {@code 0 dB}) into normalized {@code 0.0..1.0} levels
 * with smooth attack/decay filtering.
 */
public final class SpectrumNormalizer {

    public static final int DEFAULT_BANDS = 64;
    public static final int DEFAULT_THRESHOLD_DB = -60;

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
            double norm = (db - thresholdDb) / span;
            out[i] = (float) Math.max(0.0, Math.min(1.0, norm));
        }
        return out;
    }

    /**
     * Smooths {@code target} into {@code previous} in-place using fast attack and calmer decay.
     */
    public static void smoothInto(float[] previous, float[] target, float attack, float decay) {
        int len = Math.min(previous.length, target.length);
        for (int i = 0; i < len; i++) {
            float diff = target[i] - previous[i];
            float alpha = diff >= 0 ? attack : decay;
            previous[i] = Math.max(0f, Math.min(1f, previous[i] + diff * alpha));
        }
    }
}
