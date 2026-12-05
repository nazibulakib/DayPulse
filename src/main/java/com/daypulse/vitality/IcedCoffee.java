package com.daypulse.vitality;

/**
 * Chilled brewed or cold-brew coffee.
 */
public class IcedCoffee extends Beverage {

    public IcedCoffee(String name, double defaultCaffeineMg, String servingSize) {
        super(name, defaultCaffeineMg, servingSize);
    }

    @Override
    public String getCategory() {
        return "ICED_COFFEE";
    }

    @Override
    public String getCategoryNote() {
        return "Higher serving volume; cold brew can run stronger";
    }

    @Override
    public Beverage withCaffeineMg(double mg) {
        return new IcedCoffee(getName(), mg, getServingSize());
    }
}
