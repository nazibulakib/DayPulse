package com.daypulse.model;

import java.time.LocalDate;

/**
 * Immutable persistence record for a Study &amp; Focus planner task saved in JSON.
 */
public record StudyTaskRecord(
        String id,
        String title,
        String categoryCode,
        String priority,
        int targetSprints,
        int completedSprints,
        int focusedMinutes,
        boolean done,
        String sourceModule,
        LocalDate updatedDate) {
}
