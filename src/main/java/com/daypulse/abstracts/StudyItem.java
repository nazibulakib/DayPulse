package com.daypulse.abstracts;

import java.time.LocalDate;
import com.daypulse.model.CourseStudyTask;
import com.daypulse.model.DailyActionTask;
import com.daypulse.model.LabAssignmentTask;
import com.daypulse.model.StudyPriority;
import com.daypulse.model.StudyTaskRecord;

/**
 * Abstract base class representing any planned task in the Study &amp; Focus workspace.
 * Subclasses represent concrete work styles with tailored labels and sprint lengths.
 */
public abstract class StudyItem {

    private final String id;
    private final String title;
    private final StudyPriority priority;
    private final int targetSprints;
    private final String sourceModule;

    private int completedSprints;
    private int focusedMinutes;
    private boolean done;

    protected StudyItem(
            String id,
            String title,
            StudyPriority priority,
            int targetSprints,
            int completedSprints,
            int focusedMinutes,
            boolean done,
            String sourceModule) {
        if (id == null || id.trim().isEmpty()) {
            throw new IllegalArgumentException("id must not be blank");
        }
        if (title == null || title.trim().isEmpty()) {
            throw new IllegalArgumentException("title must not be blank");
        }
        this.id = id.trim();
        this.title = title.trim();
        if (priority == null) {
            this.priority = StudyPriority.NORMAL;
        } else {
            this.priority = priority;
        }
        this.targetSprints = Math.max(1, Math.min(6, targetSprints));
        this.completedSprints = Math.max(0, completedSprints);
        this.focusedMinutes = Math.max(0, focusedMinutes);
        this.done = done;
        if (sourceModule == null) {
            this.sourceModule = "";
        } else {
            this.sourceModule = sourceModule.trim();
        }
    }

    public String getId() {
        return id;
    }

    public String getTitle() {
        return title;
    }

    public StudyPriority getPriority() {
        return priority;
    }

    public int getTargetSprints() {
        return targetSprints;
    }

    public int getCompletedSprints() {
        return completedSprints;
    }

    public int getFocusedMinutes() {
        return focusedMinutes;
    }

    public boolean isDone() {
        return done;
    }

    public String getSourceModule() {
        return sourceModule;
    }

    public void setDone(boolean done) {
        this.done = done;
    }

    public void recordSprintCompleted(int minutes) {
        this.completedSprints = this.completedSprints + 1;
        if (minutes > 0) {
            this.focusedMinutes = this.focusedMinutes + minutes;
        }
    }

    public double progressFraction() {
        if (done) {
            return 1.0;
        }
        double ratio = (double) completedSprints / (double) targetSprints;
        if (ratio > 1.0) {
            return 1.0;
        }
        return ratio;
    }

    public String formatProgressSummary() {
        return completedSprints + "/" + targetSprints + " sprints (" + focusedMinutes + " min)";
    }

    public abstract String getCategoryCode();

    public abstract String getCategoryLabel();

    public abstract int defaultSprintMinutes();

    public StudyTaskRecord toRecord(LocalDate updatedDate) {
        return new StudyTaskRecord(
                id,
                title,
                getCategoryCode(),
                priority.name(),
                targetSprints,
                completedSprints,
                focusedMinutes,
                done,
                sourceModule,
                updatedDate);
    }

    public static StudyItem create(
            String id,
            String title,
            String categoryCode,
            StudyPriority priority,
            int targetSprints,
            int completedSprints,
            int focusedMinutes,
            boolean done,
            String sourceModule) {
        String code = "COURSEWORK";
        if (categoryCode != null && !categoryCode.trim().isEmpty()) {
            code = categoryCode.trim().toUpperCase();
        }
        if ("LAB".equals(code)) {
            return new LabAssignmentTask(id, title, priority, targetSprints,
                    completedSprints, focusedMinutes, done, sourceModule);
        }
        if ("ACTION".equals(code)) {
            return new DailyActionTask(id, title, priority, targetSprints,
                    completedSprints, focusedMinutes, done, sourceModule);
        }
        return new CourseStudyTask(id, title, priority, targetSprints,
                completedSprints, focusedMinutes, done, sourceModule);
    }

    public static StudyItem fromRecord(StudyTaskRecord rec) {
        return create(
                rec.id(),
                rec.title(),
                rec.categoryCode(),
                StudyPriority.fromCode(rec.priority()),
                rec.targetSprints(),
                rec.completedSprints(),
                rec.focusedMinutes(),
                rec.done(),
                rec.sourceModule());
    }
}
