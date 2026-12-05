package com.daypulse.cook;

import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Standard culinary measurement units supporting mass/volume conversions,
 * plural formatting, and alias matching from free-text recipe ingredients.
 */
public enum CookingUnit {

    GRAM("g", "g", Dimension.MASS, SystemType.METRIC, 1.0, Set.of("g", "gram", "grams", "gm", "gms")),
    KILOGRAM("kg", "kg", Dimension.MASS, SystemType.METRIC, 1000.0, Set.of("kg", "kilogram", "kilograms", "kilo", "kilos")),
    MILLILITER("ml", "ml", Dimension.VOLUME, SystemType.METRIC, 1.0, Set.of("ml", "milliliter", "milliliters", "millilitre", "millilitres")),
    LITER("l", "l", Dimension.VOLUME, SystemType.METRIC, 1000.0, Set.of("l", "liter", "liters", "litre", "litres")),

    TEASPOON("tsp", "tsp", Dimension.VOLUME, SystemType.IMPERIAL, 4.92892, Set.of("tsp", "tsps", "teaspoon", "teaspoons")),
    TABLESPOON("tbsp", "tbsp", Dimension.VOLUME, SystemType.IMPERIAL, 14.7868, Set.of("tbsp", "tbsps", "tbs", "tablespoon", "tablespoons")),
    FLUID_OUNCE("fl oz", "fl oz", Dimension.VOLUME, SystemType.IMPERIAL, 29.5735, Set.of("fl oz", "fl. oz.", "floz", "fluid ounce", "fluid ounces")),
    CUP("cup", "cups", Dimension.VOLUME, SystemType.IMPERIAL, 236.588, Set.of("c", "cup", "cups")),

    OUNCE("oz", "oz", Dimension.MASS, SystemType.IMPERIAL, 28.3495, Set.of("oz", "ounce", "ounces")),
    POUND("lb", "lbs", Dimension.MASS, SystemType.IMPERIAL, 453.592, Set.of("lb", "lbs", "pound", "pounds")),

    CLOVE("clove", "cloves", Dimension.COUNT, SystemType.NEUTRAL, 1.0, Set.of("clove", "cloves")),
    SLICE("slice", "slices", Dimension.COUNT, SystemType.NEUTRAL, 1.0, Set.of("slice", "slices")),
    CAN("can", "cans", Dimension.COUNT, SystemType.NEUTRAL, 1.0, Set.of("can", "cans", "tin", "tins")),
    PINCH("pinch", "pinches", Dimension.COUNT, SystemType.NEUTRAL, 1.0, Set.of("pinch", "pinches", "dash", "dashes")),
    BUNCH("bunch", "bunches", Dimension.COUNT, SystemType.NEUTRAL, 1.0, Set.of("bunch", "bunches")),
    LEAF("leaf", "leaves", Dimension.COUNT, SystemType.NEUTRAL, 1.0, Set.of("leaf", "leaves")),
    SPRIG("sprig", "sprigs", Dimension.COUNT, SystemType.NEUTRAL, 1.0, Set.of("sprig", "sprigs")),
    PACKET("packet", "packets", Dimension.COUNT, SystemType.NEUTRAL, 1.0, Set.of("packet", "packets", "pkg", "stick", "sticks")),
    WHOLE("", "", Dimension.COUNT, SystemType.NEUTRAL, 1.0, Set.of("whole", "piece", "pieces", "pc", "pcs")),
    UNKNOWN("", "", Dimension.UNKNOWN, SystemType.NEUTRAL, 1.0, Set.of());

    public enum Dimension {
        MASS,
        VOLUME,
        COUNT,
        UNKNOWN
    }

    public enum SystemType {
        METRIC,
        IMPERIAL,
        NEUTRAL
    }

    private static final Map<String, CookingUnit> ALIAS_MAP = buildAliasMap();

    private final String singular;
    private final String plural;
    private final Dimension dimension;
    private final SystemType systemType;
    private final double baseFactor;
    private final Set<String> aliases;

    CookingUnit(
            String singular,
            String plural,
            Dimension dimension,
            SystemType systemType,
            double baseFactor,
            Set<String> aliases) {
        this.singular = singular;
        this.plural = plural;
        this.dimension = dimension;
        this.systemType = systemType;
        this.baseFactor = baseFactor;
        this.aliases = aliases;
    }

    public String getSingular() {
        return singular;
    }

    public String getPlural() {
        return plural;
    }

    public Dimension getDimension() {
        return dimension;
    }

    public SystemType getSystemType() {
        return systemType;
    }

    /**
     * Conversion multiplier to canonical metric base (grams for {@code MASS}, mL for {@code VOLUME}).
     */
    public double getBaseFactor() {
        return baseFactor;
    }

    public String formatForQuantity(double quantity) {
        if (singular.isBlank()) {
            return "";
        }
        return quantity > 1.05 ? plural : singular;
    }

    public static Optional<CookingUnit> matchToken(String rawToken) {
        if (rawToken == null || rawToken.isBlank()) {
            return Optional.empty();
        }
        String clean = rawToken.trim().toLowerCase(Locale.ROOT).replaceAll("[.,;:]+$", "");
        if ("t".equals(rawToken.trim())) {
            return Optional.of(TEASPOON);
        }
        if ("T".equals(rawToken.trim())) {
            return Optional.of(TABLESPOON);
        }
        return Optional.ofNullable(ALIAS_MAP.get(clean));
    }

    private static Map<String, CookingUnit> buildAliasMap() {
        java.util.HashMap<String, CookingUnit> map = new java.util.HashMap<>();
        for (CookingUnit unit : values()) {
            for (String alias : unit.aliases) {
                map.put(alias.toLowerCase(Locale.ROOT), unit);
            }
        }
        return Map.copyOf(map);
    }
}
