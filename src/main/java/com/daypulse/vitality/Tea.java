package com.daypulse.vitality;

/**
 * Tea beverage (black, green, or milk tea).
 */
public class Tea extends Beverage {

    public Tea(String name, double defaultCaffeineMg, String servingSize) {
        super(name, defaultCaffeineMg, servingSize);
    }

    @Override
    public String getCategory() {
        return "TEA";
    }

    @Override
    public String getCategoryNote() {
        return "Gentle caffeine lift paired with L-theanine";
    }

    @Override
    public Beverage withCaffeineMg(double mg) {
        return new Tea(getName(), mg, getServingSize());
    }
}
