package com.daypulse.vitality;

/**
 * Plain sleep-safety rating derived from estimated caffeine remaining at bedtime.
 */
public enum SleepVerdict {
    GREAT("Great", "chip-mint", "#6EE7B7", "Well below your bedtime sleep threshold."),
    OK("OK", "chip-amber", "#FFB86B", "Near your sleep threshold; consider slowing down."),
    RISKY("Risky", "chip-coral", "#FF7A7A", "Above your sleep threshold; may affect sleep onset.");

    private final String label;
    private final String chipClass;
    private final String colorHex;
    private final String explanation;

    SleepVerdict(String label, String chipClass, String colorHex, String explanation) {
        this.label = label;
        this.chipClass = chipClass;
        this.colorHex = colorHex;
        this.explanation = explanation;
    }

    public String getLabel() {
        return label;
    }

    public String getChipClass() {
        return chipClass;
    }

    public String getColorHex() {
        return colorHex;
    }

    public String getExplanation() {
        return explanation;
    }

    /**
     * Evaluates sleep safety against a configurable bedtime threshold (default 50 mg).
     */
    public static SleepVerdict evaluate(double bedtimeMg, double thresholdMg) {
        double safeThreshold = Math.max(10.0, thresholdMg);
        if (bedtimeMg <= safeThreshold * 0.60) {
            return GREAT;
        }
        if (bedtimeMg <= safeThreshold) {
            return OK;
        }
        return RISKY;
    }
}
