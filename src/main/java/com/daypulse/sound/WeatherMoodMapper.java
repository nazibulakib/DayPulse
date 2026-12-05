package com.daypulse.sound;

import com.daypulse.weather.SkyPhase;
import com.daypulse.weather.WeatherCondition;

/**
 * Default {@link MoodMapper} strategy pairing rain/storm with lo-fi chill,
 * clear mornings with upbeat acoustic, and night with ambient/sleep tones.
 */
public class WeatherMoodMapper implements MoodMapper {

    @Override
    public MoodProfile mapMood(WeatherCondition condition, SkyPhase phase) {
        if (condition != null && condition.isRainy()) {
            return new MoodProfile("lofi", "Lo-fi / Chill", "Rainy skies match warm lo-fi beats");
        }
        if (phase == SkyPhase.NIGHT || phase == SkyPhase.DUSK) {
            return new MoodProfile("ambient", "Ambient / Sleep", "Evening calm suits slow ambient textures");
        }
        if (condition == WeatherCondition.OVERCAST || condition == WeatherCondition.FOG) {
            return new MoodProfile("chill", "Downtempo / Focus", "Overcast skies pair well with steady downtempo");
        }
        if (phase == SkyPhase.DAWN || phase == SkyPhase.DAY) {
            return new MoodProfile("acoustic", "Acoustic / Upbeat", "Bright skies invite warm acoustic energy");
        }
        return new MoodProfile("chill", "Golden Hour Chill", "Soft instrumental grooves for sunset");
    }
}
