package com.daypulse.sound;

import com.daypulse.weather.SkyPhase;
import com.daypulse.weather.WeatherCondition;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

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
