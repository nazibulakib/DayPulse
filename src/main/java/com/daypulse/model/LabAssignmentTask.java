package com.daypulse.model;

import com.daypulse.abstracts.StudyItem;

/**
 * Hands-on coding lab, assignment, or project implementation task.
 */
public class LabAssignmentTask extends StudyItem {

    public static final String CODE = "LAB";

    public LabAssignmentTask(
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
        return "Lab / Coding";
    }

    @Override
    public int defaultSprintMinutes() {
        return 50;
    }
}
