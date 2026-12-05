package com.daypulse.vitality;

import java.time.LocalDateTime;

/**
 * Immutable logged caffeine intake entry for a single day.
 */
public record DrinkLog(
        String id,
        String beverageName,
        String category,
        double caffeineMg,
        LocalDateTime consumedAt) {
}
