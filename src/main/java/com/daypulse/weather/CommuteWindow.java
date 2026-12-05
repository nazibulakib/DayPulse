package com.daypulse.weather;

import java.time.LocalDateTime;

/**
 * Candidate contiguous outdoor window (at least 60 minutes) scored by {@link CommuteAdvisor}.
 */
public record CommuteWindow(
        LocalDateTime start,
        LocalDateTime end,
        double score,
        double avgTempCelsius,
        int maxRainProbability,
        int maxUsAqi,
        double maxUv,
        boolean daylight,
        String reason) {
}
