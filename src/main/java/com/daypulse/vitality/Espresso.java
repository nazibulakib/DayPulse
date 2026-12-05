package com.daypulse.vitality;

/**
 * Concentrated espresso shot.
 */
public class Espresso extends Beverage {

    public Espresso(String name, double defaultCaffeineMg, String servingSize) {
        super(name, defaultCaffeineMg, servingSize);
    }

    @Override
    public String getCategory() {
        return "ESPRESSO";
    }

    @Override
    public String getCategoryNote() {
        return "Compact, quick-onset shot";
    }

    @Override
    public Beverage withCaffeineMg(double mg) {
        return new Espresso(getName(), mg, getServingSize());
    }
}
