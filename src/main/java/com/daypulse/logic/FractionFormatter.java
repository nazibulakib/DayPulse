package com.daypulse.logic;

import java.util.Locale;
import com.daypulse.model.CookingUnit;

/**
 * Converts scaled decimal culinary amounts into clean kitchen fractions (for imperial/count units)
 * or rounded metric numbers.
 */
public final class FractionFormatter {

    private record FractionCandidate(double value, String glyph) {
    }

    private static final FractionCandidate[] COMMON_FRACTIONS = {
            new FractionCandidate(0.0, ""),
            new FractionCandidate(1.0 / 8.0, "1/8"),
            new FractionCandidate(1.0 / 4.0, "1/4"),
            new FractionCandidate(1.0 / 3.0, "1/3"),
            new FractionCandidate(3.0 / 8.0, "3/8"),
            new FractionCandidate(1.0 / 2.0, "1/2"),
            new FractionCandidate(5.0 / 8.0, "5/8"),
            new FractionCandidate(2.0 / 3.0, "2/3"),
            new FractionCandidate(3.0 / 4.0, "3/4"),
            new FractionCandidate(7.0 / 8.0, "7/8"),
            new FractionCandidate(1.0, "1")
    };

    private FractionFormatter() {
    }

    /**
     * Formats an ingredient quantity cleanly according to its unit system.
     */
    public static String format(double quantity, CookingUnit unit) {
        if (quantity <= 0.0 || !Double.isFinite(quantity)) {
            return "";
        }
        if (unit != null && unit.getSystemType() == CookingUnit.SystemType.METRIC) {
            if (unit == CookingUnit.LITER || unit == CookingUnit.KILOGRAM) {
                return trimTrailingZero(Math.round(quantity * 100.0) / 100.0);
            }
            if (quantity >= 10.0) {
                return Long.toString(Math.round(quantity));
            }
            return trimTrailingZero(Math.round(quantity * 10.0) / 10.0);
        }

        int whole = (int) Math.floor(quantity);
        double frac = quantity - whole;
        FractionCandidate best = COMMON_FRACTIONS[0];
        double bestDiff = Double.MAX_VALUE;
        for (FractionCandidate c : COMMON_FRACTIONS) {
            double diff = Math.abs(frac - c.value());
            if (diff < bestDiff) {
                bestDiff = diff;
                best = c;
            }
        }
        if ("1".equals(best.glyph())) {
            return Integer.toString(whole + 1);
        }
        if (best.glyph().isEmpty()) {
            if (whole > 0) {
                return Integer.toString(whole);
            }
            return formatDecimal(quantity);
        }
        if (whole == 0) {
            return best.glyph();
        }
        return whole + " " + best.glyph();
    }

    private static String formatDecimal(double value) {
        return trimTrailingZero(Math.round(value * 100.0) / 100.0);
    }

    private static String trimTrailingZero(double rounded) {
        if (Math.abs(rounded - Math.rint(rounded)) < 1e-6) {
            return Long.toString(Math.round(rounded));
        }
        return String.format(Locale.ROOT, "%.2f", rounded).replaceAll("0+$", "").replaceAll("\\.$", "");
    }
}
