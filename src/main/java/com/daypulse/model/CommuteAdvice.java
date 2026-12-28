package com.daypulse.model;

import java.util.List;

/**
 * Output from {@link CommuteAdvisor} containing the top window, ranked alternatives,
 * protective gear recommendations, and a concise explanation.
 */
public record CommuteAdvice(
        CommuteWindow bestWindow,
        List<CommuteWindow> alternatives,
        List<String> gearAdvice,
        String summaryReason) {
}
