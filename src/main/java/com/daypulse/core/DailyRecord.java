package com.daypulse.core;

import java.time.LocalDate;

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
        long listeningSeconds) {

    public static final long MEANINGFUL_LISTENING_SECONDS = 10 * 60L;

    public static DailyRecord empty(LocalDate date) {
        return new DailyRecord(date, false, 0, 0, 0, 0, 0, 0L);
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

    public DailyRecord withViewedPulse() {
        return new DailyRecord(date, true, drinksLogged, articlesRead, focusMinutes,
                focusSessionsCompleted, recipesScaled, listeningSeconds);
    }

    public DailyRecord withDrinkLogged() {
        return new DailyRecord(date, viewedPulse, drinksLogged + 1, articlesRead, focusMinutes,
                focusSessionsCompleted, recipesScaled, listeningSeconds);
    }

    public DailyRecord withArticleRead() {
        return new DailyRecord(date, viewedPulse, drinksLogged, articlesRead + 1, focusMinutes,
                focusSessionsCompleted, recipesScaled, listeningSeconds);
    }

    public DailyRecord withFocusCompleted(int minutes) {
        return new DailyRecord(date, viewedPulse, drinksLogged, articlesRead, focusMinutes + Math.max(0, minutes),
                focusSessionsCompleted + 1, recipesScaled, listeningSeconds);
    }

    public DailyRecord withRecipeScaled() {
        return new DailyRecord(date, viewedPulse, drinksLogged, articlesRead, focusMinutes,
                focusSessionsCompleted, recipesScaled + 1, listeningSeconds);
    }

    public DailyRecord withListeningSecondsAdded(long seconds) {
        return new DailyRecord(date, viewedPulse, drinksLogged, articlesRead, focusMinutes,
                focusSessionsCompleted, recipesScaled, listeningSeconds + Math.max(0L, seconds));
    }
}
