package com.daypulse.model;

import com.daypulse.abstracts.StudyItem;

/**
 * Lecture review, chapter study, or exam preparation task.
 */
public class CourseStudyTask extends StudyItem {

    public static final String CODE = "COURSEWORK";

    public CourseStudyTask(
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
        return "Coursework";
    }

    @Override
    public int defaultSprintMinutes() {
        return 50;
    }
}
