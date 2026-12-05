package com.daypulse.cook;

import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class KitchenTimelineTest {

    private static final class StepClock extends Clock {
        private Instant current;

        StepClock(Instant initial) {
            this.current = initial;
        }

        void plusSeconds(long s) {
            current = current.plusSeconds(s);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return current;
        }
    }

    @Test
    void alignsUnequalDishesToSimultaneousFinishAndDetectsBusyMoments() {
        Recipe roastChicken = new Recipe(
                "dish-chicken", "Herb Roast Chicken", "Main", "Global", "", "", 4,
                0, 40,
                List.of(),
                List.of(
                        new RecipeStep(1, "Season chicken thighs.", 5, false, null, false),
                        new RecipeStep(2, "Roast in oven for 30 minutes.", 30, true, 400.0, false),
                        new RecipeStep(3, "Carve and plate hot.", 5, false, null, false)
                ),
                "Test");

        Recipe garlicGreens = new Recipe(
                "dish-greens", "Garlic Sautéed Spinach", "Side", "Global", "", "", 4,
                0, 10,
                List.of(),
                List.of(
                        new RecipeStep(1, "Wash & chop spinach leaves.", 4, false, null, false),
                        new RecipeStep(2, "Sauté with garlic and butter.", 6, false, null, false)
                ),
                "Test");

        TimelineScheduler.KitchenTimelinePlan plan =
                TimelineScheduler.buildSynchronizedPlan(List.of(roastChicken, garlicGreens));

        assertEquals(40, plan.totalDurationMinutes());
        assertEquals(2, plan.lanes().size());

        TimelineScheduler.TimelineLane chickenLane = plan.lanes().get(0);
        TimelineScheduler.TimelineLane greensLane = plan.lanes().get(1);

        assertEquals(0, chickenLane.startOffsetMinutes());
        assertEquals(40, chickenLane.endMinute());

        // 10-minute side dish waits until minute 30 so both finish together at minute 40!
        assertEquals(30, greensLane.startOffsetMinutes());
        assertEquals(40, greensLane.endMinute());

        // From minute 35 to 40, Chicken carving (35-40) AND Greens sautéing (34-40) are both hands-on -> busy overlap!
        assertFalse(plan.busyMoments().isEmpty());
        TimelineScheduler.BusyOverlap overlap = plan.busyMoments().get(0);
        assertEquals(35, overlap.startMinute());
        assertEquals(40, overlap.endMinute());
        assertEquals(2, overlap.dishTitles().size());
    }

    @Test
    void runnerEmitsBoundaryAlertsOnceWithoutDuplicates() {
        Recipe side = new Recipe(
                "side-1", "Toast", "Side", "Global", "", "", 2, 0, 5,
                List.of(),
                List.of(
                        new RecipeStep(1, "Slice bread.", 2, false, null, false),
                        new RecipeStep(2, "Toast slices until golden.", 3, true, null, false)
                ),
                "Test");
        TimelineScheduler.KitchenTimelinePlan plan = TimelineScheduler.buildSynchronizedPlan(List.of(side));

        StepClock clock = new StepClock(Instant.parse("2026-12-05T18:00:00Z"));
        TimelineRunner runner = new TimelineRunner(clock);
        runner.setPlan(plan);
        runner.startOrResume();

        List<TimelineScheduler.TimelineAlert> atZero = runner.tick();
        assertEquals(1, atZero.size());
        assertEquals(1, atZero.get(0).stepNumber());

        // Same instant should not fire duplicate alert
        assertTrue(runner.tick().isEmpty());

        clock.plusSeconds(120); // minute 2 -> step 2 begins
        List<TimelineScheduler.TimelineAlert> atMin2 = runner.tick();
        assertEquals(1, atMin2.size());
        assertEquals(2, atMin2.get(0).stepNumber());

        clock.plusSeconds(180); // minute 5 -> finishes & stops runner
        runner.tick();
        assertFalse(runner.isRunning());
    }
}
