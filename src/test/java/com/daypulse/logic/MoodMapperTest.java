package com.daypulse.logic;

import com.daypulse.model.SkyPhase;
import com.daypulse.model.WeatherCondition;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;
import com.daypulse.interfaces.MoodMapper;
import com.daypulse.model.MoodProfile;

class MoodMapperTest {

    @Test
    void mapsWeatherConditionsAndSkyPhasesFromMoodTagsJson() {
        MoodMapper mapper = new WeatherMoodMapper();

        MoodProfile rainy = mapper.mapMood(WeatherCondition.RAIN, SkyPhase.DAY);
        assertEquals("lofi", rainy.primaryTag());
        assertTrue(rainy.displayLabel().toLowerCase().contains("lo-fi"));

        MoodProfile night = mapper.mapMood(WeatherCondition.CLEAR, SkyPhase.NIGHT);
        assertEquals("ambient", night.primaryTag());

        MoodProfile overcast = mapper.mapMood(WeatherCondition.OVERCAST, SkyPhase.DAY);
        assertEquals("chill", overcast.primaryTag());

        MoodProfile morning = mapper.mapMood(WeatherCondition.CLEAR, SkyPhase.DAWN);
        assertEquals("acoustic", morning.primaryTag());

        MoodProfile golden = mapper.mapMood(WeatherCondition.PARTLY_CLOUDY, SkyPhase.GOLDEN_HOUR);
        assertEquals("chill", golden.primaryTag());
    }
}
