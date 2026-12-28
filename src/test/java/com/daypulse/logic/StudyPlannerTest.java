package com.daypulse.logic;

import com.daypulse.io.JsonStore;
import com.daypulse.io.Vault;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import com.daypulse.abstracts.StudyItem;
import com.daypulse.model.CourseStudyTask;
import com.daypulse.model.DailyActionTask;
import com.daypulse.model.LabAssignmentTask;
import com.daypulse.model.StudyPriority;
import com.daypulse.model.StudyTaskRecord;

class StudyPlannerTest {

    @TempDir
    Path tempDir;

    @Test
    void polymorphicHierarchySuppliesLabelsAndSprintCadence() {
        StudyItem course = new CourseStudyTask("c1", "OOP notes", StudyPriority.HIGH, 2, 0, 0, false, "");
        StudyItem lab = new LabAssignmentTask("l1", "Array lab", StudyPriority.HIGH, 3, 0, 0, false, "");
        StudyItem read = new DailyActionTask("r1", "Read article", StudyPriority.NORMAL, 1, 0, 0, false, "VeriRead");

        assertEquals("Coursework", course.getCategoryLabel());
        assertEquals(50, course.defaultSprintMinutes());
        assertEquals("Lab / Coding", lab.getCategoryLabel());
        assertEquals(50, lab.defaultSprintMinutes());
        assertEquals("Reading / Prep", read.getCategoryLabel());
        assertEquals(25, read.defaultSprintMinutes());

        lab.recordSprintCompleted(50);
        assertEquals(1, lab.getCompletedSprints());
        assertEquals(50, lab.getFocusedMinutes());
        assertEquals(1.0 / 3.0, lab.progressFraction(), 1e-6);
    }

    @Test
    void engineSortsPendingHighPriorityFirstAndComputesTotals() {
        StudyItem doneHigh = new CourseStudyTask("1", "Done item", StudyPriority.HIGH, 2, 2, 50, true, "");
        StudyItem pendingNormal = new DailyActionTask("2", "Normal item", StudyPriority.NORMAL, 1, 0, 0, false, "");
        StudyItem pendingHigh = new LabAssignmentTask("3", "Urgent lab", StudyPriority.HIGH, 3, 1, 50, false, "");

        List<StudyItem> sorted = StudyPlannerEngine.sortQueue(List.of(doneHigh, pendingNormal, pendingHigh));
        assertEquals("Urgent lab", sorted.get(0).getTitle());
        assertEquals("Normal item", sorted.get(1).getTitle());
        assertEquals("Done item", sorted.get(2).getTitle());

        assertEquals(1, StudyPlannerEngine.countCompleted(sorted));
        assertEquals(2, StudyPlannerEngine.countPending(sorted));
        assertEquals(3, StudyPlannerEngine.countCompletedSprints(sorted));
        assertEquals(6, StudyPlannerEngine.countPlannedSprints(sorted));
        assertEquals(100, StudyPlannerEngine.sumFocusedMinutes(sorted));
        assertEquals(33, StudyPlannerEngine.completionPercent(sorted));
        assertEquals("Urgent lab", StudyPlannerEngine.nextSuggestedTask(sorted).getTitle());
    }

    @Test
    void vaultPersistsStudyTaskRecordsRoundTrip() throws Exception {
        Clock clock = Clock.fixed(Instant.parse("2026-12-16T06:00:00Z"), ZoneOffset.UTC);
        Vault vault = new Vault(tempDir, new JsonStore(), clock);

        LocalDate today = LocalDate.of(2026, 12, 16);
        List<StudyTaskRecord> input = List.of(
                new CourseStudyTask("t1", "Study inheritance", StudyPriority.HIGH, 2, 1, 25, false, "")
                        .toRecord(today),
                new DailyActionTask("t2", "Read tech digest", StudyPriority.NORMAL, 1, 1, 25, true, "VeriRead")
                        .toRecord(today)
        );
        vault.saveStudyTasks(input);

        List<StudyTaskRecord> loaded = vault.loadStudyTasks();
        assertEquals(2, loaded.size());
        StudyItem first = StudyItem.fromRecord(loaded.get(0));
        assertInstanceOf(CourseStudyTask.class, first);
        assertEquals("Study inheritance", first.getTitle());
        assertEquals(1, first.getCompletedSprints());

        StudyItem second = StudyItem.fromRecord(loaded.get(1));
        assertInstanceOf(DailyActionTask.class, second);
        assertTrue(second.isDone());
        assertEquals("VeriRead", second.getSourceModule());
    }
}
