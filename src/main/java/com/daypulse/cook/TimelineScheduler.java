package com.daypulse.cook;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Backward-scheduling multi-dish coordinator that aligns uneven cooking times so all
 * selected dishes finish simultaneously, while flagging overlapping hands-on intervals.
 */
public final class TimelineScheduler {

    public enum StepKind {
        PREP("Prep"),
        ACTIVE("Active"),
        PASSIVE("Simmer / Bake");

        private final String label;

        StepKind(String label) {
            this.label = label;
        }

        public String getLabel() {
            return label;
        }
    }

    public record ScheduledStep(
            String dishId,
            String dishTitle,
            int stepNumber,
            String instruction,
            StepKind kind,
            int startMinute,
            int endMinute) {

        public int durationMinutes() {
            return Math.max(1, endMinute - startMinute);
        }
    }

    public record TimelineLane(
            String dishId,
            String dishTitle,
            int dishDurationMinutes,
            int startOffsetMinutes,
            int endMinute,
            List<ScheduledStep> steps) {
    }

    public record TimelineAlert(
            int triggerMinute,
            String dishId,
            String dishTitle,
            int stepNumber,
            String instruction,
            StepKind kind) {

        public String displayText() {
            return String.format(Locale.ROOT, "Min %d · %s (Step %d): %s",
                    triggerMinute, dishTitle, stepNumber, instruction);
        }
    }

    public record BusyOverlap(int startMinute, int endMinute, List<String> dishTitles) {
        public String displayText() {
            return String.format(Locale.ROOT, "Busy window min %d–%d: hands-on attention needed for %s",
                    startMinute, endMinute, String.join(" & ", dishTitles));
        }
    }

    public record KitchenTimelinePlan(
            int totalDurationMinutes,
            List<TimelineLane> lanes,
            List<TimelineAlert> alerts,
            List<BusyOverlap> busyMoments) {

        public boolean isEmpty() {
            return lanes.isEmpty();
        }
    }

    private TimelineScheduler() {
    }

    /**
     * Backward-schedules all {@code dishes} so every dish's final step lands at {@code totalDurationMinutes}.
     */
    public static KitchenTimelinePlan buildSynchronizedPlan(List<Recipe> dishes) {
        if (dishes == null || dishes.isEmpty()) {
            return new KitchenTimelinePlan(0, List.of(), List.of(), List.of());
        }

        record DishSpecs(Recipe recipe, List<ScheduledStep> rawRelativeSteps, int totalMins) {
        }

        List<DishSpecs> specs = new ArrayList<>();
        int maxDuration = 0;

        for (Recipe dish : dishes) {
            if (dish == null) {
                continue;
            }
            List<ScheduledStep> relative = extractStepsForDish(dish);
            int total = relative.stream().mapToInt(ScheduledStep::durationMinutes).sum();
            maxDuration = Math.max(maxDuration, total);
            specs.add(new DishSpecs(dish, relative, total));
        }

        List<TimelineLane> lanes = new ArrayList<>(specs.size());
        List<TimelineAlert> alerts = new ArrayList<>();

        for (DishSpecs spec : specs) {
            int startOffset = Math.max(0, maxDuration - spec.totalMins());
            int cursor = startOffset;
            List<ScheduledStep> alignedSteps = new ArrayList<>(spec.rawRelativeSteps().size());
            for (ScheduledStep s : spec.rawRelativeSteps()) {
                int end = cursor + s.durationMinutes();
                ScheduledStep placed = new ScheduledStep(
                        spec.recipe().id(),
                        spec.recipe().title(),
                        s.stepNumber(),
                        s.instruction(),
                        s.kind(),
                        cursor,
                        end);
                alignedSteps.add(placed);
                alerts.add(new TimelineAlert(
                        cursor,
                        spec.recipe().id(),
                        spec.recipe().title(),
                        s.stepNumber(),
                        s.instruction(),
                        s.kind()));
                cursor = end;
            }
            lanes.add(new TimelineLane(
                    spec.recipe().id(),
                    spec.recipe().title(),
                    spec.totalMins(),
                    startOffset,
                    cursor,
                    List.copyOf(alignedSteps)));
        }

        alerts.sort(Comparator.comparingInt(TimelineAlert::triggerMinute)
                .thenComparing(TimelineAlert::dishTitle)
                .thenComparingInt(TimelineAlert::stepNumber));

        List<BusyOverlap> busyMoments = detectBusyOverlaps(maxDuration, lanes);
        return new KitchenTimelinePlan(maxDuration, List.copyOf(lanes), List.copyOf(alerts), busyMoments);
    }

    private static List<ScheduledStep> extractStepsForDish(Recipe dish) {
        List<RecipeStep> steps = dish.steps();
        List<ScheduledStep> out = new ArrayList<>();
        int sumStepMins = steps.stream().mapToInt(RecipeStep::durationMinutes).sum();
        int stepIdx = 0;

        if (dish.prepMinutes() > 0 && (steps.isEmpty() || (sumStepMins + 3 <= dish.totalMinutes() && !looksLikePrep(steps.get(0).instruction())))) {
            out.add(new ScheduledStep(
                    dish.id(),
                    dish.title(),
                    stepIdx++,
                    "Prep & measure ingredients for " + dish.title(),
                    StepKind.PREP,
                    0,
                    Math.min(30, dish.prepMinutes())));
        }

        if (steps.isEmpty()) {
            int cook = Math.max(5, dish.cookMinutes());
            out.add(new ScheduledStep(
                    dish.id(),
                    dish.title(),
                    1,
                    "Cook " + dish.title(),
                    StepKind.ACTIVE,
                    0,
                    cook));
            return out;
        }

        for (int i = 0; i < steps.size(); i++) {
            RecipeStep rs = steps.get(i);
            StepKind kind = classifyStep(rs, i == 0);
            out.add(new ScheduledStep(
                    dish.id(),
                    dish.title(),
                    rs.stepNumber(),
                    rs.instruction(),
                    kind,
                    0,
                    Math.max(1, rs.durationMinutes())));
        }
        return out;
    }

    static StepKind classifyStep(RecipeStep step, boolean firstStep) {
        if (step.passive()) {
            return StepKind.PASSIVE;
        }
        String lower = step.instruction().toLowerCase(Locale.ROOT);
        if (firstStep && looksLikePrep(lower)) {
            return StepKind.PREP;
        }
        if (lower.contains("chop") || lower.contains("dice") || lower.contains("whisk")
                || lower.contains("measure") || lower.contains("peel") || lower.contains("rinse")) {
            return StepKind.PREP;
        }
        return StepKind.ACTIVE;
    }

    private static boolean looksLikePrep(String text) {
        String lower = text.toLowerCase(Locale.ROOT);
        return lower.contains("chop") || lower.contains("slice") || lower.contains("whisk")
                || lower.contains("mix") || lower.contains("rinse") || lower.contains("dice")
                || lower.contains("prep") || lower.contains("preheat");
    }

    private static List<BusyOverlap> detectBusyOverlaps(int totalMins, List<TimelineLane> lanes) {
        if (totalMins <= 0 || lanes.size() < 2) {
            return List.of();
        }
        List<BusyOverlap> merged = new ArrayList<>();
        int activeStart = -1;
        List<String> currentDishes = List.of();

        for (int minute = 0; minute < totalMins; minute++) {
            Set<String> handsOnDishes = new LinkedHashSet<>();
            for (TimelineLane lane : lanes) {
                for (ScheduledStep step : lane.steps()) {
                    if (step.kind() != StepKind.PASSIVE && minute >= step.startMinute() && minute < step.endMinute()) {
                        handsOnDishes.add(lane.dishTitle());
                        break;
                    }
                }
            }
            if (handsOnDishes.size() >= 2) {
                List<String> dishList = List.copyOf(handsOnDishes);
                if (activeStart < 0) {
                    activeStart = minute;
                    currentDishes = dishList;
                } else if (!currentDishes.equals(dishList)) {
                    merged.add(new BusyOverlap(activeStart, minute, currentDishes));
                    activeStart = minute;
                    currentDishes = dishList;
                }
            } else if (activeStart >= 0) {
                merged.add(new BusyOverlap(activeStart, minute, currentDishes));
                activeStart = -1;
                currentDishes = List.of();
            }
        }
        if (activeStart >= 0) {
            merged.add(new BusyOverlap(activeStart, totalMins, currentDishes));
        }
        return List.copyOf(merged);
    }
}
