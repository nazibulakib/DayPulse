package com.daypulse.logic;

import java.util.ArrayList;
import java.util.List;
import com.daypulse.model.Recipe;
import com.daypulse.model.RecipeStep;

/**
 * Converts conventional oven baking/roasting temperatures and cooking durations into
 * Air Fryer equivalents (-25 °F / ~-15 °C and -20% cooking time) with shake/safety reminders.
 */
public final class AirFryerConverter {

    public record AirFryerResult(
            int ovenTempF,
            int ovenTempC,
            int ovenMinutes,
            int airFryerTempF,
            int airFryerTempC,
            int airFryerMinutes,
            int shakeAtMinute,
            List<String> tips) {

        public String summaryLine() {
            String shake = "";
            if (shakeAtMinute > 0) {
                shake = " · shake/flip at min " + shakeAtMinute;
            }
            return airFryerTempF + " °F (" + airFryerTempC + " °C) for " + airFryerMinutes + " min" + shake;
        }
    }

    private AirFryerConverter() {
    }

    /**
     * Converts an oven temperature + duration into recommended Air Fryer settings.
     */
    public static AirFryerResult convert(double tempValue, boolean inputIsCelsius, int ovenMinutes) {
        double rawF;
        double rawC;
        if (inputIsCelsius) {
            rawF = tempValue * 9.0 / 5.0 + 32.0;
            rawC = tempValue;
        } else {
            rawF = tempValue;
            rawC = (tempValue - 32.0) * 5.0 / 9.0;
        }

        int ovenF = (int) Math.round(rawF);
        int ovenC = (int) Math.round(rawC);

        int afF = clampInt(roundNearestFive(rawF - 25.0), 175, 410);
        int afC = clampInt(roundNearestFive((afF - 32.0) * 5.0 / 9.0), 80, 210);

        int cleanMins = Math.max(1, ovenMinutes);
        int afMins = Math.max(1, (int) Math.round(cleanMins * 0.8));
        int shakeAt = 0;
        if (afMins >= 8) {
            shakeAt = Math.round(afMins / 2.0f);
        }

        List<String> tips = new ArrayList<>();
        tips.add("Reduced heat by 25 °F (15 °C) and cook time by 20% for convection airflow.");
        if (shakeAt > 0) {
            tips.add("Shake basket or flip food halfway at minute " + shakeAt + " for even browning.");
        }
        tips.add("Arrange items in a single uncrowded layer; check doneness 2 minutes early.");
        return new AirFryerResult(ovenF, ovenC, cleanMins, afF, afC, afMins, shakeAt, List.copyOf(tips));
    }

    /**
     * Scans a recipe's steps for oven temperatures and converts matching steps automatically.
     */
    public static List<AirFryerResult> convertRecipeSteps(Recipe recipe) {
        if (recipe == null || recipe.steps().isEmpty()) {
            return List.of();
        }
        Double lastSeenTemp = null;
        boolean lastSeenCelsius = false;
        List<AirFryerResult> results = new ArrayList<>();

        for (RecipeStep step : recipe.steps()) {
            if (step.ovenTempValue() != null) {
                lastSeenTemp = step.ovenTempValue();
                lastSeenCelsius = step.celsius();
            }
            String lower = step.instruction().toLowerCase();
            boolean isOvenCook = lower.contains("bake") || lower.contains("roast") || lower.contains("broil");
            if (isOvenCook && lastSeenTemp != null) {
                results.add(convert(lastSeenTemp, lastSeenCelsius, step.durationMinutes()));
            }
        }
        if (results.isEmpty() && lastSeenTemp != null) {
            int fallbackMins = 20;
            if (recipe.cookMinutes() > 0) {
                fallbackMins = recipe.cookMinutes();
            }
            results.add(convert(lastSeenTemp, lastSeenCelsius, fallbackMins));
        }
        return List.copyOf(results);
    }

    private static int roundNearestFive(double value) {
        return (int) (Math.round(value / 5.0) * 5);
    }

    private static int clampInt(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }
}
