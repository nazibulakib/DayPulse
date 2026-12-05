package com.daypulse.weather;

import com.daypulse.core.CityLocation;
import com.daypulse.core.DemoOverrides;
import com.daypulse.core.DemoOverrides.AqiOverride;
import com.daypulse.core.DemoOverrides.TimeOfDayOverride;
import com.daypulse.core.DemoOverrides.WeatherConditionOverride;
import com.daypulse.sound.WeatherMoodMapper;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.LocalTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class SkyStateTest {

    private final WeatherSnapshot baseline = new WeatherSnapshot(
            CityLocation.DHAKA, 24.0, WeatherCondition.CLEAR, 10, 2.0, 12.0, 30,
            LocalTime.of(6, 26), LocalTime.of(17, 11), List.of(), Instant.now(), false);

    @Test
    void resolvesSolarPhasesFromSunriseAndSunset() {
        assertEquals(SkyPhase.DAWN, SkyState.compute(baseline, LocalTime.of(6, 15), DemoOverrides.none()).phase());
        assertEquals(SkyPhase.DAY, SkyState.compute(baseline, LocalTime.of(12, 0), DemoOverrides.none()).phase());
        assertEquals(SkyPhase.GOLDEN_HOUR, SkyState.compute(baseline, LocalTime.of(16, 40), DemoOverrides.none()).phase());
        assertEquals(SkyPhase.DUSK, SkyState.compute(baseline, LocalTime.of(17, 30), DemoOverrides.none()).phase());
        assertEquals(SkyPhase.NIGHT, SkyState.compute(baseline, LocalTime.of(22, 0), DemoOverrides.none()).phase());
    }

    @Test
    void devPanelOverridesSupportClearDayNightHeavyRainAndHighAqi() {
        SkyState clearDay = SkyState.compute(baseline, LocalTime.of(22, 0),
                new DemoOverrides(WeatherConditionOverride.CLEAR, AqiOverride.GOOD, TimeOfDayOverride.DAY, false));
        assertEquals(SkyPhase.DAY, clearDay.phase());
        assertTrue(clearDay.sunArcProgress() > 0.2);
        assertEquals(0.0, clearDay.rainIntensity());

        SkyState night = SkyState.compute(baseline, LocalTime.of(12, 0),
                new DemoOverrides(WeatherConditionOverride.CLEAR, AqiOverride.GOOD, TimeOfDayOverride.NIGHT, false));
        assertEquals(SkyPhase.NIGHT, night.phase());
        assertTrue(night.sunArcProgress() < 0);
        assertTrue(night.moonArcProgress() >= 0.0);

        SkyState heavyRain = SkyState.compute(baseline, LocalTime.of(12, 0),
                new DemoOverrides(WeatherConditionOverride.HEAVY_RAIN, AqiOverride.LIVE, TimeOfDayOverride.DAY, false));
        assertEquals(1.0, heavyRain.rainIntensity());
        assertTrue(heavyRain.cloudCover() > 0.9);

        SkyState highAqi = SkyState.compute(baseline, LocalTime.of(12, 0),
                new DemoOverrides(WeatherConditionOverride.LIVE, AqiOverride.HIGH, TimeOfDayOverride.DAY, false));
        assertEquals(175, highAqi.usAqi());
        assertTrue(highAqi.amberHazeAlpha() > 0.35);

        WeatherMoodMapper mapper = new WeatherMoodMapper();
        assertEquals("lofi", mapper.mapMood(WeatherCondition.HEAVY_RAIN, SkyPhase.DAY).primaryTag());
        assertEquals("ambient", mapper.mapMood(WeatherCondition.CLEAR, SkyPhase.NIGHT).primaryTag());
    }
}
