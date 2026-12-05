package com.daypulse.core;

import java.time.Instant;
import java.time.LocalTime;

/**
 * Sealed hierarchy of cross-module domain events published on {@link AppEventBus}.
 */
public sealed interface DayPulseEvent permits
        DayPulseEvent.PulseViewed,
        DayPulseEvent.WeatherUpdated,
        DayPulseEvent.DrinkLogged,
        DayPulseEvent.ArticleRead,
        DayPulseEvent.FocusSessionCompleted,
        DayPulseEvent.RecipeScaled,
        DayPulseEvent.TrackStarted,
        DayPulseEvent.PlaybackStateChanged,
        DayPulseEvent.ListeningLogged,
        DayPulseEvent.KitchenAlertFired,
        DayPulseEvent.SettingsChanged,
        DayPulseEvent.DemoOverridesChanged,
        DayPulseEvent.StreakUpdated,
        DayPulseEvent.MoodSoundtrackRequested,
        DayPulseEvent.OpenSettingsRequested,
        DayPulseEvent.OpenExternalUrlRequested {

    Instant occurredAt();

    record PulseViewed(Instant occurredAt, String cityName) implements DayPulseEvent {}

    record WeatherUpdated(
            Instant occurredAt,
            String cityName,
            double temperatureCelsius,
            int usAqi,
            LocalTime sunrise,
            LocalTime sunset,
            boolean fromCache) implements DayPulseEvent {}

    record DrinkLogged(Instant occurredAt, String beverageName, double caffeineMg) implements DayPulseEvent {}

    record ArticleRead(Instant occurredAt, String title, String url, int wordCount) implements DayPulseEvent {}

    record FocusSessionCompleted(Instant occurredAt, int durationMinutes, String label) implements DayPulseEvent {}

    record RecipeScaled(Instant occurredAt, String recipeTitle, int servings) implements DayPulseEvent {}

    record TrackStarted(Instant occurredAt, String trackTitle, String artist, String sourceLabel)
            implements DayPulseEvent {}

    record PlaybackStateChanged(Instant occurredAt, String stateName) implements DayPulseEvent {}

    record ListeningLogged(Instant occurredAt, long secondsAdded, String sourceLabel) implements DayPulseEvent {}

    record KitchenAlertFired(Instant occurredAt, String dishName, String stepInstruction) implements DayPulseEvent {}

    record SettingsChanged(Instant occurredAt, Settings settings) implements DayPulseEvent {}

    record DemoOverridesChanged(Instant occurredAt, DemoOverrides overrides) implements DayPulseEvent {}

    record StreakUpdated(Instant occurredAt, StreakState streakState, DailyRecord todayRecord)
            implements DayPulseEvent {}

    record MoodSoundtrackRequested(Instant occurredAt, com.daypulse.sound.MoodProfile mood, boolean switchWorkspace)
            implements DayPulseEvent {}

    record OpenSettingsRequested(Instant occurredAt)
            implements DayPulseEvent {}

    record OpenExternalUrlRequested(Instant occurredAt, String url)
            implements DayPulseEvent {}
}
