package com.daypulse.logic;

import java.util.Arrays;
import com.daypulse.model.EqPreset;

/**
 * 10-band equalizer configuration clamped to JavaFX {@code EqualizerBand} limits (-24..+12 dB).
 */
public class Equalizer {

    public static final int BAND_COUNT = 10;
    public static final double MIN_GAIN_DB = -24.0;
    public static final double MAX_GAIN_DB = 12.0;
    public static final String[] BAND_LABELS = { "32", "64", "125", "250", "500", "1k", "2k", "4k", "8k", "16k" };

    private boolean enabled = true;
    private EqPreset preset = EqPreset.FLAT;
    private final double[] bandGains = new double[BAND_COUNT];

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public EqPreset getPreset() {
        return preset;
    }

    public void applyPreset(EqPreset preset) {
        if (preset != null) {
            this.preset = preset;
        } else {
            this.preset = EqPreset.FLAT;
        }
        if (this.preset != EqPreset.CUSTOM) {
            double[] presetGains = this.preset.copyGains();
            for (int i = 0; i < BAND_COUNT; i++) {
                bandGains[i] = clampGain(presetGains[i]);
            }
        }
    }

    public double[] getBandGains() {
        return bandGains.clone();
    }

    public void setBandGain(int index, double gainDb) {
        if (index < 0 || index >= BAND_COUNT) {
            return;
        }
        bandGains[index] = clampGain(gainDb);
        preset = EqPreset.CUSTOM;
    }

    public void setAllGains(double[] gains, EqPreset presetName) {
        if (gains != null) {
            for (int i = 0; i < Math.min(BAND_COUNT, gains.length); i++) {
                bandGains[i] = clampGain(gains[i]);
            }
        }
        if (presetName != null) {
            this.preset = presetName;
        } else {
            this.preset = EqPreset.CUSTOM;
        }
    }

    public static double clampGain(double gainDb) {
        return Math.max(MIN_GAIN_DB, Math.min(MAX_GAIN_DB, gainDb));
    }

    @Override
    public String toString() {
        return "Equalizer{enabled=" + enabled + ", preset=" + preset + ", gains=" + Arrays.toString(bandGains) + "}";
    }
}
