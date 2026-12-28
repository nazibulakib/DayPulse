package com.daypulse.logic;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;
import com.daypulse.model.EqPreset;

class EqAndSpectrumTest {

    @Test
    void equalizerAppliesPresetsAndClampsBandGains() {
        Equalizer eq = new Equalizer();
        eq.applyPreset(EqPreset.BASS_BOOST);
        assertEquals(EqPreset.BASS_BOOST, eq.getPreset());
        assertEquals(6.5, eq.getBandGains()[0], 1e-6);

        eq.setBandGain(0, 30.0);
        eq.setBandGain(9, -40.0);
        assertEquals(EqPreset.CUSTOM, eq.getPreset());
        assertEquals(Equalizer.MAX_GAIN_DB, eq.getBandGains()[0], 1e-6);
        assertEquals(Equalizer.MIN_GAIN_DB, eq.getBandGains()[9], 1e-6);
    }

    @Test
    void normalizesDbMagnitudesToUnitRangeAndSmoothsAttackDecay() {
        float[] raw = {-60.0f, -30.0f, 0.0f, -90.0f, 5.0f};
        float[] norm = SpectrumNormalizer.normalize(raw, -60.0);

        assertEquals(0.0f, norm[0], 1e-5f);
        assertEquals(0.5f, norm[1], 1e-5f);
        assertEquals(1.0f, norm[2], 1e-5f);
        assertEquals(0.0f, norm[3], 1e-5f);
        assertEquals(1.0f, norm[4], 1e-5f);

        float[] prev = {0.0f, 1.0f};
        float[] target = {1.0f, 0.0f};
        SpectrumNormalizer.smoothInto(prev, target, 0.5f, 0.2f);
        assertEquals(0.5f, prev[0], 1e-5f);
        assertEquals(0.8f, prev[1], 1e-5f);
    }

    @Test
    void detectsLiveEnergyAndShapesBandsWithoutOscillatingWhenIdle() {
        float[] silent = new float[SpectrumNormalizer.DEFAULT_BANDS];
        assertFalse(SpectrumNormalizer.hasEnergy(silent, 0.015f));

        float[] quietAudio = new float[SpectrumNormalizer.DEFAULT_BANDS];
        quietAudio[2] = 0.12f;
        assertTrue(SpectrumNormalizer.hasEnergy(quietAudio, 0.015f));

        float[] shaped = new float[SpectrumNormalizer.DEFAULT_BANDS];
        SpectrumNormalizer.shapeInto(shaped, quietAudio, 1.0);
        assertTrue(shaped[2] > 0.5f, "Subtle live FFT peaks should auto-gain perceptually");

        float[] mutedShaped = new float[SpectrumNormalizer.DEFAULT_BANDS];
        SpectrumNormalizer.shapeInto(mutedShaped, quietAudio, 0.0);
        assertTrue(shaped[2] > mutedShaped[2], "Higher playback volume should produce stronger amplitude");
    }
}
