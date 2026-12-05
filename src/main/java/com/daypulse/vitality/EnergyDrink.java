package com.daypulse.vitality;

/**
 * Carbonated energy beverage.
 */
public class EnergyDrink extends Beverage {

    public EnergyDrink(String name, double defaultCaffeineMg, String servingSize) {
        super(name, defaultCaffeineMg, servingSize);
    }

    @Override
    public String getCategory() {
        return "ENERGY_DRINK";
    }

    @Override
    public String getCategoryNote() {
        return "High-dose can; watch afternoon intake before bedtime";
    }

    @Override
    public Beverage withCaffeineMg(double mg) {
        return new EnergyDrink(getName(), mg, getServingSize());
    }
}
