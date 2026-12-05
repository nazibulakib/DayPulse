package com.daypulse.vitality;

/**
 * User-defined custom drink entry.
 */
public class CustomDrink extends Beverage {

    public CustomDrink(String name, double defaultCaffeineMg, String servingSize) {
        super(name, defaultCaffeineMg, servingSize);
    }

    @Override
    public String getCategory() {
        return "CUSTOM";
    }

    @Override
    public String getCategoryNote() {
        return "Custom user-entered caffeine estimate";
    }

    @Override
    public Beverage withCaffeineMg(double mg) {
        return new CustomDrink(getName(), mg, getServingSize());
    }
}
