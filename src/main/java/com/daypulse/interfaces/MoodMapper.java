package com.daypulse.interfaces;

import com.daypulse.model.SkyPhase;
import com.daypulse.model.WeatherCondition;
import com.daypulse.model.MoodProfile;

/**
 * Strategy interface mapping weather conditions and solar phase to a fitting music mood.
 */
public interface MoodMapper {

    MoodProfile mapMood(WeatherCondition condition, SkyPhase phase);
}
