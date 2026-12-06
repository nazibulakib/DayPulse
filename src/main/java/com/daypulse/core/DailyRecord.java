package com.daypulse.core;

import java.time.LocalDate;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Per-day activity summary stored in {@code ~/.daypulse/daily/<date>.json}.
 */
public record DailyRecord(
        LocalDate date,
        boolean viewedPulse,
        int drinksLogged,
        int articlesRead,
        int focusMinutes,
        int focusSessionsCompleted,
        int recipesScaled,
        long listeningSeconds,
        Map<String, Long> stationSeconds) {

    public static final long MEANINGFUL_LISTENING_SECONDS = 10 * 60L;

    public DailyRecord {
        stationSeconds = stationSeconds == null ? Map.of() : Map.copyOf(stationSeconds);
    }

    public DailyRecord(
            LocalDate date,
            boolean viewedPulse,
            int drinksLogged,
            int articlesRead,
            int focusMinutes,
            int focusSessionsCompleted,
            int recipesScaled,
            long listeningSeconds) {
        this(date, viewedPulse, drinksLogged, articlesRead, focusMinutes,
                focusSessionsCompleted, recipesScaled, listeningSeconds, Map.of());
    }

    public static DailyRecord empty(LocalDate date) {
        return new DailyRecord(date, false, 0, 0, 0, 0, 0, 0L, Map.of());
    }

    /**
     * A day counts toward the user's daily streak when at least one meaningful action
     * occurred across any DayPulse workspace.
     */
    public boolean countsForStreak() {
        return viewedPulse
                || drinksLogged > 0
                || articlesRead > 0
                || focusSessionsCompleted > 0
                || recipesScaled > 0
                || listeningSeconds >= MEANINGFUL_LISTENING_SECONDS;
    }

    public int stationsListenedCount() {
        return stationSeconds.size();
    }

    public String topStationName() {
        return stationSeconds.entrySet().stream()
                .max(Map.Entry.<String, Long>comparingByValue()
                        .thenComparing(Map.Entry.comparingByKey(Comparator.reverseOrder())))
                .map(Map.Entry::getKey)
                .orElse("");
    }

    public DailyRecord withViewedPulse() {
        return new DailyRecord(date, true, drinksLogged, articlesRead, focusMinutes,
                focusSessionsCompleted, recipesScaled, listeningSeconds, stationSeconds);
    }

    public DailyRecord withDrinkLogged() {
        return new DailyRecord(date, viewedPulse, drinksLogged + 1, articlesRead, focusMinutes,
                focusSessionsCompleted, recipesScaled, listeningSeconds, stationSeconds);
    }

    public DailyRecord withArticleRead() {
        return new DailyRecord(date, viewedPulse, drinksLogged, articlesRead + 1, focusMinutes,
                focusSessionsCompleted, recipesScaled, listeningSeconds, stationSeconds);
    }

    public DailyRecord withFocusCompleted(int minutes) {
        return new DailyRecord(date, viewedPulse, drinksLogged, articlesRead, focusMinutes + Math.max(0, minutes),
                focusSessionsCompleted + 1, recipesScaled, listeningSeconds, stationSeconds);
    }

    public DailyRecord withRecipeScaled() {
        return new DailyRecord(date, viewedPulse, drinksLogged, articlesRead, focusMinutes,
                focusSessionsCompleted, recipesScaled + 1, listeningSeconds, stationSeconds);
    }

    public DailyRecord withListeningSecondsAdded(long seconds) {
        return withListeningSecondsAdded(seconds, "");
    }

    public DailyRecord withListeningSecondsAdded(long seconds, String stationName) {
        long safeSec = Math.max(0L, seconds);
        Map<String, Long> updated = new LinkedHashMap<>(stationSeconds);
        if (stationName != null && !stationName.isBlank()) {
            updated.merge(stationName.trim(), safeSec, Long::sum);
        }
        return new DailyRecord(date, viewedPulse, drinksLogged, articlesRead, focusMinutes,
                focusSessionsCompleted, recipesScaled, listeningSeconds + safeSec, updated);
    }

    public DailyRecord withStationTuned(String stationName) {
        if (stationName == null || stationName.isBlank()) {
            return this;
        }
        Map<String, Long> updated = new LinkedHashMap<>(stationSeconds);
        updated.putIfAbsent(stationName.trim(), 0L);
        return new DailyRecord(date, viewedPulse, drinksLogged, articlesRead, focusMinutes,
                focusSessionsCompleted, recipesScaled, listeningSeconds, updated);
    }
}
