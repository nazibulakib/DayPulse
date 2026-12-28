package com.daypulse.interfaces;

import com.daypulse.model.MoodProfile;

import java.time.Instant;
import java.time.LocalTime;
import com.daypulse.model.DailyRecord;
import com.daypulse.model.DemoOverrides;
import com.daypulse.model.Settings;
import com.daypulse.model.StreakState;

/**
 * Sealed hierarchy of cross-module domain events published on {@link AppEventBus}.
 */
public sealed interface DayPulseEvent permits
        DayPulseEvent.PulseViewed,
        DayPulseEvent.WeatherUpdated,
        DayPulseEvent.StudyTaskCompleted,
        DayPulseEvent.ArticleRead,
        DayPulseEvent.FocusSessionCompleted,
        DayPulseEvent.RecipeScaled,
        DayPulseEvent.StationTuned,
        DayPulseEvent.PlaybackStateChanged,
        DayPulseEvent.ListeningLogged,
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

    record StudyTaskCompleted(Instant occurredAt, String taskTitle, String categoryLabel) implements DayPulseEvent {}

    record ArticleRead(Instant occurredAt, String title, String url, int wordCount) implements DayPulseEvent {}

    record FocusSessionCompleted(Instant occurredAt, int durationMinutes, String label) implements DayPulseEvent {}

    record RecipeScaled(Instant occurredAt, String recipeTitle, int servings) implements DayPulseEvent {}

    record StationTuned(Instant occurredAt, com.daypulse.model.Station station) implements DayPulseEvent {}

    record PlaybackStateChanged(Instant occurredAt, String stateName) implements DayPulseEvent {}

    record ListeningLogged(Instant occurredAt, long secondsAdded, String sourceLabel) implements DayPulseEvent {}

    record SettingsChanged(Instant occurredAt, Settings settings) implements DayPulseEvent {}

    record DemoOverridesChanged(Instant occurredAt, DemoOverrides overrides) implements DayPulseEvent {}

    record StreakUpdated(Instant occurredAt, StreakState streakState, DailyRecord todayRecord)
            implements DayPulseEvent {}

    record MoodSoundtrackRequested(
            Instant occurredAt,
            MoodProfile mood,
            boolean switchWorkspace,
            int presetSlot) implements DayPulseEvent {

        public MoodSoundtrackRequested(Instant occurredAt, MoodProfile mood, boolean switchWorkspace) {
            this(occurredAt, mood, switchWorkspace, 0);
        }
    }

    record OpenSettingsRequested(Instant occurredAt)
            implements DayPulseEvent {}

    record OpenExternalUrlRequested(Instant occurredAt, String url)
            implements DayPulseEvent {}
}
