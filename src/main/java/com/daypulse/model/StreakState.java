package com.daypulse.model;

import java.time.LocalDate;

/**
 * Persisted streak state stored in {@code ~/.daypulse/streaks.json}.
 */
public record StreakState(
        int currentStreak,
        int longestStreak,
        LocalDate lastActiveDate) {

    public static StreakState empty() {
        return new StreakState(0, 0, null);
    }
}
