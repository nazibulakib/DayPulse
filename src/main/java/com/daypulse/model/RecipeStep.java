package com.daypulse.model;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Single cooking instruction extracted from a recipe with inferred duration (minutes),
 * active vs passive classification, and optional oven temperature metadata.
 */
public record RecipeStep(
        int stepNumber,
        String instruction,
        int durationMinutes,
        boolean passive,
        Double ovenTempValue,
        boolean celsius) {

    private static final Pattern TIME_PATTERN = Pattern.compile(
            "(?i)(?:about\\s+|approx\\.?\\s*)?(?:(\\d+(?:\\.\\d+)?)\\s*(?:-|–|to)\\s*)?(\\d+(?:\\.\\d+)?)\\s*(hours?|hrs?|hr|minutes?|mins?|min)\\b");

    private static final Pattern TEMP_PATTERN = Pattern.compile(
            "(?i)\\b(\\d{2,3})\\s*(?:°|degrees?\\s*)?([fc])\\b|\\bpreheat(?:\\s+oven)?\\s+to\\s+(\\d{2,3})\\b");

    public static RecipeStep fromInstruction(int stepNumber, String rawInstruction) {
        String clean = "";
        if (rawInstruction != null) {
            clean = rawInstruction.replaceAll("\\s+", " ").trim();
        }
        int durationMins = extractDurationMinutes(clean);
        if (durationMins <= 0) {
            durationMins = inferDefaultDuration(clean);
        }
        boolean passive = isPassiveInstruction(clean);

        Double tempVal = null;
        boolean isC = false;
        Matcher tm = TEMP_PATTERN.matcher(clean);
        if (tm.find()) {
            if (tm.group(1) != null && tm.group(2) != null) {
                tempVal = Double.parseDouble(tm.group(1));
                isC = "c".equalsIgnoreCase(tm.group(2));
            } else if (tm.group(3) != null) {
                double parsed = Double.parseDouble(tm.group(3));
                tempVal = parsed;
                isC = parsed <= 260; // <= 260 in preheat could be C or low F; >= 275 is certainly F
            }
        }
        return new RecipeStep(stepNumber, clean, Math.max(1, durationMins), passive, tempVal, isC);
    }

    private static int extractDurationMinutes(String text) {
        Matcher m = TIME_PATTERN.matcher(text);
        int totalMinutes = 0;
        while (m.find()) {
            double high = Double.parseDouble(m.group(2));
            double val = high;
            if (m.group(1) != null) {
                val = (Double.parseDouble(m.group(1)) + high) / 2.0;
            }
            String unit = m.group(3).toLowerCase(Locale.ROOT);
            int mins;
            if (unit.startsWith("h")) {
                mins = (int) Math.round(val * 60.0);
            } else {
                mins = (int) Math.round(val);
            }
            totalMinutes = Math.max(totalMinutes, Math.min(180, mins));
        }
        return totalMinutes;
    }

    private static int inferDefaultDuration(String text) {
        String lower = text.toLowerCase(Locale.ROOT);
        if (lower.contains("boil") || lower.contains("simmer") || lower.contains("bake") || lower.contains("roast")) {
            return 10;
        }
        if (lower.contains("chop") || lower.contains("whisk") || lower.contains("mix") || lower.contains("stir")) {
            return 3;
        }
        return 4;
    }

    private static boolean isPassiveInstruction(String text) {
        String lower = text.toLowerCase(Locale.ROOT);
        return lower.contains("bake")
                || lower.contains("roast")
                || lower.contains("simmer")
                || lower.contains("marinate")
                || lower.contains("chill")
                || lower.contains("rest")
                || lower.contains("cool")
                || lower.contains("soak")
                || lower.contains("preheat")
                || lower.contains("air fry");
    }
}
