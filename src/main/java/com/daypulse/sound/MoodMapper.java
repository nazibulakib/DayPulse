package com.daypulse.sound;

import com.daypulse.weather.SkyPhase;
import com.daypulse.weather.WeatherCondition;

/**
 * Strategy interface mapping weather conditions and solar phase to a fitting music mood.
 */
public interface MoodMapper {

    MoodProfile mapMood(WeatherCondition condition, SkyPhase phase);
}
