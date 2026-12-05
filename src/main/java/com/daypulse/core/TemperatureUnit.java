package com.daypulse.core;

/**
 * Temperature display unit preference.
 */
public enum TemperatureUnit {
    CELSIUS("°C"),
    FAHRENHEIT("°F");

    private final String symbol;

    TemperatureUnit(String symbol) {
        this.symbol = symbol;
    }

    public String getSymbol() {
        return symbol;
    }

    public double formatValue(double celsius) {
        return this == CELSIUS ? celsius : (celsius * 9.0 / 5.0) + 32.0;
    }
}
