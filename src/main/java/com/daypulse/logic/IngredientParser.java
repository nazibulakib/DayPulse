package com.daypulse.logic;

import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import com.daypulse.model.CookingUnit;
import com.daypulse.model.Ingredient;

/**
 * Parses messy free-text ingredient lines into structured {@link Ingredient} records
 * and supports metric/imperial unit conversion with ingredient-aware density mapping.
 */
public final class IngredientParser {

    private static final Map<Character, Double> UNICODE_FRACTIONS = Map.ofEntries(
            Map.entry('½', 0.5),
            Map.entry('⅓', 1.0 / 3.0),
            Map.entry('⅔', 2.0 / 3.0),
            Map.entry('¼', 0.25),
            Map.entry('¾', 0.75),
            Map.entry('⅕', 0.2),
            Map.entry('⅖', 0.4),
            Map.entry('⅗', 0.6),
            Map.entry('⅘', 0.8),
            Map.entry('⅙', 1.0 / 6.0),
            Map.entry('⅚', 5.0 / 6.0),
            Map.entry('⅛', 0.125),
            Map.entry('⅜', 0.375),
            Map.entry('⅝', 0.625),
            Map.entry('⅞', 0.875)
    );

    private static final Pattern LEADING_NUMBER_PATTERN = Pattern.compile(
            "^\\s*(\\d+\\s+\\d+/\\d+|\\d+/\\d+|\\d+(?:\\.\\d+)?|\\.[0-9]+)"
                    + "(?:\\s*(?:-|–|to)\\s*(\\d+\\s+\\d+/\\d+|\\d+/\\d+|\\d+(?:\\.\\d+)?))?"
                    + "(.*)$");

    private IngredientParser() {
    }

    /**
     * Parses a separate measure string + ingredient name (e.g., TheMealDB {@code strMeasure} + {@code strIngredient}).
     */
    public static Ingredient parsePair(String measure, String ingredientName) {
        String m = "";
        if (measure != null) {
            m = measure.trim();
        }
        String n = "";
        if (ingredientName != null) {
            n = ingredientName.trim();
        }
        String combined = m + " " + n;
        if (m.isBlank()) {
            combined = n;
        }
        return parseLine(combined);
    }

    /**
     * Parses a single ingredient string such as {@code "1 1/2 cups butter, softened"}.
     */
    public static Ingredient parseLine(String rawInput) {
        if (rawInput == null || rawInput.isBlank()) {
            return new Ingredient("", null, CookingUnit.UNKNOWN, "", "");
        }
        String raw = rawInput.trim().replaceAll("\\s+", " ");
        String expanded = normalizeUnicodeFractions(raw);

        Double quantity = null;
        String remainder = expanded;
        Matcher matcher = LEADING_NUMBER_PATTERN.matcher(expanded);
        if (matcher.matches()) {
            String firstToken = matcher.group(1);
            String rangeEndToken = matcher.group(2);
            double firstVal = parseNumericToken(firstToken);
            if (rangeEndToken != null && !rangeEndToken.isBlank()) {
                double secondVal = parseNumericToken(rangeEndToken);
                quantity = (firstVal + secondVal) / 2.0;
            } else {
                quantity = firstVal;
            }
            remainder = matcher.group(3).trim();
        }

        // Split parenthetical/comma notes after matching leading number
        StringBuilder notesBuilder = new StringBuilder();
        remainder = extractNotes(remainder, notesBuilder);

        // Handle glued unit right after number (e.g. "200g" -> "g flour" after number split if no space)
        CookingUnit unit = CookingUnit.UNKNOWN;
        String name = remainder;

        if (!remainder.isEmpty()) {
            // Check 2-word unit ("fl oz")
            String lowerRem = remainder.toLowerCase(Locale.ROOT);
            if (lowerRem.startsWith("fl oz ") || lowerRem.equals("fl oz") || lowerRem.startsWith("fl. oz.")) {
                unit = CookingUnit.FLUID_OUNCE;
                name = remainder.replaceFirst("(?i)^fl\\.?\\s*oz\\.?\\s*", "").trim();
            } else {
                int sp = remainder.indexOf(' ');
                String firstWord = remainder;
                String afterFirst = "";
                if (sp > 0) {
                    firstWord = remainder.substring(0, sp);
                    afterFirst = remainder.substring(sp + 1).trim();
                }
                CookingUnit matched = CookingUnit.matchToken(firstWord);
                if (matched != null && !afterFirst.isBlank()) {
                    unit = matched;
                    name = afterFirst;
                } else if (quantity != null && matched != null && afterFirst.isBlank()) {
                    unit = matched;
                    name = "";
                } else if (quantity != null) {
                    unit = CookingUnit.WHOLE;
                }
            }
        }

        // Clean leading "of " after unit ("1 cup of milk" -> "milk")
        if (name.toLowerCase(Locale.ROOT).startsWith("of ")) {
            name = name.substring(3).trim();
        }

        // Check trailing qualitative phrases when quantity is absent ("salt to taste")
        if (quantity == null && notesBuilder.isEmpty()) {
            String lowerName = name.toLowerCase(Locale.ROOT);
            if (lowerName.endsWith(" to taste")) {
                notesBuilder.append("to taste");
                name = name.substring(0, name.length() - " to taste".length()).trim();
            }
        }

        String finalName = name;
        if (finalName.isBlank()) {
            finalName = raw;
        }
        return new Ingredient(
                raw,
                quantity,
                unit,
                finalName,
                notesBuilder.toString().trim());
    }

    /**
     * Converts a structured {@link Ingredient} between metric and imperial representations when applicable.
     */
    public static Ingredient convertUnitSystem(Ingredient ingredient, boolean targetMetric) {
        if (ingredient == null || !ingredient.hasNumericQuantity() || ingredient.unit() == null) {
            return ingredient;
        }
        CookingUnit unit = ingredient.unit();
        if (unit.getSystemType() == CookingUnit.SystemType.NEUTRAL
                || unit.getDimension() == CookingUnit.Dimension.COUNT
                || unit.getDimension() == CookingUnit.Dimension.UNKNOWN) {
            return ingredient;
        }
        double qty = ingredient.quantity();
        String lowerName = ingredient.name().toLowerCase(Locale.ROOT);

        if (targetMetric) {
            if (unit.getSystemType() == CookingUnit.SystemType.METRIC) {
                return ingredient;
            }
            if (unit.getDimension() == CookingUnit.Dimension.MASS) {
                double grams = qty * unit.getBaseFactor();
                if (grams >= 1000.0) {
                    return new Ingredient(ingredient.rawText(), grams / 1000.0, CookingUnit.KILOGRAM,
                            ingredient.name(), ingredient.notes());
                }
                return new Ingredient(ingredient.rawText(), grams, CookingUnit.GRAM,
                        ingredient.name(), ingredient.notes());
            }
            // Volume imperial -> metric mL/L or g for dry solids
            double ml = qty * unit.getBaseFactor();
            if (isDrySolidIngredient(lowerName)) {
                double grams = ml * dryGramsPerMl(lowerName);
                if (grams >= 1000.0) {
                    return new Ingredient(ingredient.rawText(), grams / 1000.0, CookingUnit.KILOGRAM,
                            ingredient.name(), ingredient.notes());
                }
                return new Ingredient(ingredient.rawText(), grams, CookingUnit.GRAM,
                        ingredient.name(), ingredient.notes());
            }
            if (ml >= 1000.0) {
                return new Ingredient(ingredient.rawText(), ml / 1000.0, CookingUnit.LITER,
                        ingredient.name(), ingredient.notes());
            }
            return new Ingredient(ingredient.rawText(), ml, CookingUnit.MILLILITER,
                    ingredient.name(), ingredient.notes());
        } else {
            if (unit.getSystemType() == CookingUnit.SystemType.IMPERIAL) {
                return ingredient;
            }
            if (unit.getDimension() == CookingUnit.Dimension.MASS) {
                double grams = qty * unit.getBaseFactor();
                if (grams >= 453.592) {
                    return new Ingredient(ingredient.rawText(), grams / CookingUnit.POUND.getBaseFactor(),
                            CookingUnit.POUND, ingredient.name(), ingredient.notes());
                }
                return new Ingredient(ingredient.rawText(), grams / CookingUnit.OUNCE.getBaseFactor(),
                        CookingUnit.OUNCE, ingredient.name(), ingredient.notes());
            }
            double ml = qty * unit.getBaseFactor();
            if (ml >= 59.0) {
                return new Ingredient(ingredient.rawText(), ml / CookingUnit.CUP.getBaseFactor(),
                        CookingUnit.CUP, ingredient.name(), ingredient.notes());
            }
            if (ml >= 14.5) {
                return new Ingredient(ingredient.rawText(), ml / CookingUnit.TABLESPOON.getBaseFactor(),
                        CookingUnit.TABLESPOON, ingredient.name(), ingredient.notes());
            }
            return new Ingredient(ingredient.rawText(), ml / CookingUnit.TEASPOON.getBaseFactor(),
                    CookingUnit.TEASPOON, ingredient.name(), ingredient.notes());
        }
    }

    private static String normalizeUnicodeFractions(String raw) {
        StringBuilder sb = new StringBuilder(raw.length() + 8);
        for (int i = 0; i < raw.length(); i++) {
            char ch = raw.charAt(i);
            Double frac = UNICODE_FRACTIONS.get(ch);
            if (frac != null) {
                if (!sb.isEmpty() && Character.isDigit(sb.charAt(sb.length() - 1))) {
                    sb.append(' ');
                }
                sb.append(fractionAsAscii(ch));
                if (i + 1 < raw.length() && Character.isLetter(raw.charAt(i + 1))) {
                    sb.append(' ');
                }
            } else {
                sb.append(ch);
            }
        }
        return sb.toString().replaceAll("\\s+", " ").trim();
    }

    private static String fractionAsAscii(char ch) {
        switch (ch) {
            case '½':
                return "1/2";
            case '⅓':
                return "1/3";
            case '⅔':
                return "2/3";
            case '¼':
                return "1/4";
            case '¾':
                return "3/4";
            case '⅕':
                return "1/5";
            case '⅖':
                return "2/5";
            case '⅗':
                return "3/5";
            case '⅘':
                return "4/5";
            case '⅙':
                return "1/6";
            case '⅚':
                return "5/6";
            case '⅛':
                return "1/8";
            case '⅜':
                return "3/8";
            case '⅝':
                return "5/8";
            case '⅞':
                return "7/8";
            default:
                return "0";
        }
    }

    private static double parseNumericToken(String token) {
        String clean = token.trim();
        int space = clean.indexOf(' ');
        if (space > 0) {
            double whole = Double.parseDouble(clean.substring(0, space).trim());
            double frac = parseSimpleFractionOrDecimal(clean.substring(space + 1).trim());
            return whole + frac;
        }
        return parseSimpleFractionOrDecimal(clean);
    }

    private static double parseSimpleFractionOrDecimal(String token) {
        int slash = token.indexOf('/');
        if (slash > 0) {
            double num = Double.parseDouble(token.substring(0, slash).trim());
            double den = Double.parseDouble(token.substring(slash + 1).trim());
            if (den == 0) {
                return 0.0;
            }
            return num / den;
        }
        return Double.parseDouble(token);
    }

    private static String extractNotes(String input, StringBuilder notes) {
        String text = input;
        Matcher parens = Pattern.compile("\\(([^)]+)\\)").matcher(text);
        StringBuffer stripped = new StringBuffer();
        while (parens.find()) {
            if (!notes.isEmpty()) {
                notes.append(", ");
            }
            notes.append(parens.group(1).trim());
            parens.appendReplacement(stripped, " ");
        }
        parens.appendTail(stripped);
        text = stripped.toString().replaceAll("\\s+", " ").trim();

        int comma = text.indexOf(',');
        if (comma > 0 && comma < text.length() - 1) {
            String notePart = text.substring(comma + 1).trim();
            text = text.substring(0, comma).trim();
            if (!notes.isEmpty()) {
                notes.append(", ");
            }
            notes.append(notePart);
        }
        return text;
    }

    private static boolean isDrySolidIngredient(String lowerName) {
        return lowerName.contains("flour")
                || lowerName.contains("sugar")
                || lowerName.contains("butter")
                || lowerName.contains("rice")
                || lowerName.contains("oat")
                || lowerName.contains("cocoa")
                || lowerName.contains("cornstarch")
                || lowerName.contains("cheese");
    }

    private static double dryGramsPerMl(String lowerName) {
        if (lowerName.contains("flour") || lowerName.contains("cocoa")) {
            return 0.51; // ~120g per cup
        }
        if (lowerName.contains("sugar") || lowerName.contains("butter")) {
            return 0.85; // ~200g per cup
        }
        if (lowerName.contains("oat")) {
            return 0.38; // ~90g per cup
        }
        return 0.65;
    }
}
