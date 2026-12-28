package com.daypulse.model;

/**
 * Priority levels for Study &amp; Focus planner tasks.
 */
public enum StudyPriority {
    HIGH("High", 1),
    NORMAL("Normal", 2);

    private final String label;
    private final int sortWeight;

    StudyPriority(String label, int sortWeight) {
        this.label = label;
        this.sortWeight = sortWeight;
    }

    public String getLabel() {
        return label;
    }

    public int getSortWeight() {
        return sortWeight;
    }

    public static StudyPriority fromCode(String code) {
        if (code != null && "HIGH".equalsIgnoreCase(code.trim())) {
            return HIGH;
        }
        return NORMAL;
    }

    @Override
    public String toString() {
        return label;
    }
}
