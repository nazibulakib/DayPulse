package com.daypulse.vitality;

import java.util.Objects;

/**
 * Abstract base class representing a caffeinated beverage in the Vitality catalog.
 * Subclasses represent distinct drink categories with tailored serving guidance.
 */
public abstract class Beverage {

    private final String name;
    private final double defaultCaffeineMg;
    private final String servingSize;

    protected Beverage(String name, double defaultCaffeineMg, String servingSize) {
        this.name = Objects.requireNonNull(name, "name must not be null");
        this.defaultCaffeineMg = Math.max(0.0, defaultCaffeineMg);
        this.servingSize = Objects.requireNonNull(servingSize, "servingSize must not be null");
    }

    public String getName() {
        return name;
    }

    public double getDefaultCaffeineMg() {
        return defaultCaffeineMg;
    }

    public String getServingSize() {
        return servingSize;
    }

    /**
     * Category identifier used for persistence and catalog mapping.
     */
    public abstract String getCategory();

    /**
     * Short descriptive note about typical caffeine absorption/strength.
     */
    public abstract String getCategoryNote();

    /**
     * Creates a custom-dose copy for logging when the user tweaks mg.
     */
    public abstract Beverage withCaffeineMg(double mg);

    @Override
    public String toString() {
        return name + " (~" + Math.round(defaultCaffeineMg) + " mg)";
    }
}
