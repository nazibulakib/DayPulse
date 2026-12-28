package com.daypulse.logic;

import java.util.ArrayList;
import java.util.List;
import com.daypulse.abstracts.StudyItem;
import com.daypulse.model.CourseStudyTask;
import com.daypulse.model.DailyActionTask;
import com.daypulse.model.LabAssignmentTask;
import com.daypulse.model.StudyPriority;

/**
 * Loop-based planning calculations for sorting tasks, aggregating daily progress,
 * and selecting the next study priority.
 */
public final class StudyPlannerEngine {

    private StudyPlannerEngine() {
    }

    public static List<StudyItem> sortQueue(List<StudyItem> items) {
        List<StudyItem> sorted = new ArrayList<>();
        if (items == null) {
            return sorted;
        }
        for (int i = 0; i < items.size(); i++) {
            StudyItem item = items.get(i);
            if (item != null) {
                sorted.add(item);
            }
        }
        // Simple insertion-style exchange sort: pending before done, HIGH before NORMAL
        for (int i = 0; i < sorted.size() - 1; i++) {
            for (int j = i + 1; j < sorted.size(); j++) {
                StudyItem a = sorted.get(i);
                StudyItem b = sorted.get(j);
                if (comesBefore(b, a)) {
                    sorted.set(i, b);
                    sorted.set(j, a);
                }
            }
        }
        return sorted;
    }

    private static boolean comesBefore(StudyItem candidate, StudyItem current) {
        if (candidate.isDone() != current.isDone()) {
            return !candidate.isDone();
        }
        return candidate.getPriority().getSortWeight() < current.getPriority().getSortWeight();
    }

    public static int countCompleted(List<StudyItem> items) {
        if (items == null) {
            return 0;
        }
        int doneCount = 0;
        for (int i = 0; i < items.size(); i++) {
            StudyItem item = items.get(i);
            if (item != null && item.isDone()) {
                doneCount++;
            }
        }
        return doneCount;
    }

    public static int countPending(List<StudyItem> items) {
        if (items == null) {
            return 0;
        }
        int pendingCount = 0;
        for (int i = 0; i < items.size(); i++) {
            StudyItem item = items.get(i);
            if (item != null && !item.isDone()) {
                pendingCount++;
            }
        }
        return pendingCount;
    }

    public static int countCompletedSprints(List<StudyItem> items) {
        if (items == null) {
            return 0;
        }
        int total = 0;
        for (int i = 0; i < items.size(); i++) {
            StudyItem item = items.get(i);
            if (item != null) {
                total = total + item.getCompletedSprints();
            }
        }
        return total;
    }

    public static int countPlannedSprints(List<StudyItem> items) {
        if (items == null) {
            return 0;
        }
        int total = 0;
        for (int i = 0; i < items.size(); i++) {
            StudyItem item = items.get(i);
            if (item != null) {
                total = total + item.getTargetSprints();
            }
        }
        return total;
    }

    public static int sumFocusedMinutes(List<StudyItem> items) {
        if (items == null) {
            return 0;
        }
        int total = 0;
        for (int i = 0; i < items.size(); i++) {
            StudyItem item = items.get(i);
            if (item != null) {
                total = total + item.getFocusedMinutes();
            }
        }
        return total;
    }

    public static int completionPercent(List<StudyItem> items) {
        if (items == null || items.isEmpty()) {
            return 0;
        }
        int valid = 0;
        int done = 0;
        for (int i = 0; i < items.size(); i++) {
            StudyItem item = items.get(i);
            if (item != null) {
                valid++;
                if (item.isDone()) {
                    done++;
                }
            }
        }
        if (valid == 0) {
            return 0;
        }
        return (int) Math.round((done * 100.0) / valid);
    }

    public static StudyItem nextSuggestedTask(List<StudyItem> items) {
        List<StudyItem> sorted = sortQueue(items);
        for (int i = 0; i < sorted.size(); i++) {
            StudyItem item = sorted.get(i);
            if (item != null && !item.isDone()) {
                return item;
            }
        }
        return null;
    }

    public static List<StudyItem> defaultStarterTasks() {
        List<StudyItem> starters = new ArrayList<>();
        starters.add(new CourseStudyTask(
                "starter-oop",
                "Review OOP inheritance & polymorphism notes",
                StudyPriority.HIGH,
                2, 0, 0, false, ""));
        starters.add(new LabAssignmentTask(
                "starter-lab",
                "Practice Java loops & array exercises",
                StudyPriority.HIGH,
                2, 0, 0, false, ""));
        starters.add(new DailyActionTask(
                "starter-read",
                "Read today's VeriRead briefing without distractions",
                StudyPriority.NORMAL,
                1, 0, 0, false, "VeriRead"));
        return starters;
    }
}
