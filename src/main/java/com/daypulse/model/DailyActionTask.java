package com.daypulse.model;

import com.daypulse.abstracts.StudyItem;

/**
 * Focused 25-minute daily action such as reading a VeriRead article, prepping a CookShift
 * dish, or taking a safe outdoor break.
 */
public class DailyActionTask extends StudyItem {

    public static final String CODE = "ACTION";

    public DailyActionTask(
            String id,
            String title,
            StudyPriority priority,
            int targetSprints,
            int completedSprints,
            int focusedMinutes,
            boolean done,
            String sourceModule) {
        super(id, title, priority, targetSprints, completedSprints, focusedMinutes, done, sourceModule);
    }

    @Override
    public String getCategoryCode() {
        return CODE;
    }

    @Override
    public String getCategoryLabel() {
        return "Reading / Prep";
    }

    @Override
    public int defaultSprintMinutes() {
        return 25;
    }
}
