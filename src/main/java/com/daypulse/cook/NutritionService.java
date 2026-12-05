package com.daypulse.cook;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.logging.Logger;

/**
 * Estimates per-serving and total recipe macronutrients using bundled staple nutrition data
 * ({@code /data/nutrition-ref.json}) with optional enrichment via {@link OpenFoodFactsClient}.
 */
public class NutritionService {

    public record IngredientNutrition(
            String ingredientDisplay,
            double estimatedGrams,
            double kcal,
            double proteinGrams,
            double carbsGrams,
            double fatGrams,
            double fiberGrams,
            String sourceTag) {
    }

    public record RecipeNutritionSummary(
            int servings,
            double perServingKcal,
            double perServingProteinG,
            double perServingCarbsG,
            double perServingFatG,
            double perServingFiberG,
            double totalKcal,
            int matchedCount,
            int totalCount,
            boolean usedOpenFoodFacts,
            List<IngredientNutrition> breakdown,
            String disclaimer) {
    }

    private record RefEntry(
            String keyword,
            double kcal,
            double protein,
            double carbs,
            double fat,
            double fiber,
            double gramsPerCup,
            double gramsPerWhole) {
    }

    private static final Logger LOG = Logger.getLogger(NutritionService.class.getName());
    private static final String RESOURCE_PATH = "/data/nutrition-ref.json";
    public static final String ATTRIBUTION_DISCLAIMER =
            "Approximate estimate from staple food tables & Open Food Facts (ODbL). Values vary by brand and prep.";

    private final List<RefEntry> refEntries;
    private final OpenFoodFactsClient offClient;

    public NutritionService(OpenFoodFactsClient offClient) {
        this(offClient, NutritionService.class.getResourceAsStream(RESOURCE_PATH));
    }

    public NutritionService(OpenFoodFactsClient offClient, InputStream customStream) {
        this.offClient = offClient;
        this.refEntries = loadRefEntries(customStream);
    }

    public RecipeNutritionSummary estimate(Recipe recipe, boolean allowLiveLookup) {
        if (recipe == null) {
            return new RecipeNutritionSummary(1, 0, 0, 0, 0, 0, 0, 0, 0, false, List.of(), ATTRIBUTION_DISCLAIMER);
        }
        int servings = Math.max(1, recipe.servings());
        double sumKcal = 0;
        double sumProt = 0;
        double sumCarb = 0;
        double sumFat = 0;
        double sumFiber = 0;
        int matched = 0;
        boolean usedOff = false;
        List<IngredientNutrition> items = new ArrayList<>();

        for (Ingredient ing : recipe.ingredients()) {
            Optional<RefEntry> local = matchLocalRef(ing.name());
            if (local.isPresent()) {
                RefEntry ref = local.get();
                double grams = estimateGrams(ing, ref.gramsPerCup(), ref.gramsPerWhole());
                double mult = grams / 100.0;
                double k = ref.kcal() * mult;
                double p = ref.protein() * mult;
                double c = ref.carbs() * mult;
                double f = ref.fat() * mult;
                double fb = ref.fiber() * mult;
                sumKcal += k;
                sumProt += p;
                sumCarb += c;
                sumFat += f;
                sumFiber += fb;
                matched++;
                items.add(new IngredientNutrition(ing.displayText(), grams, k, p, c, f, fb, "Ref: " + ref.keyword()));
                continue;
            }

            if (allowLiveLookup && offClient != null && ing.hasNumericQuantity()) {
                try {
                    Optional<OpenFoodFactsClient.ProductNutrition> off = offClient.lookupByIngredientName(ing.name());
                    if (off.isPresent()) {
                        OpenFoodFactsClient.ProductNutrition pn = off.get();
                        double grams = estimateGrams(ing, 160.0, 120.0);
                        double mult = grams / 100.0;
                        double k = pn.kcalPer100g() * mult;
                        double p = pn.proteinPer100g() * mult;
                        double c = pn.carbsPer100g() * mult;
                        double f = pn.fatPer100g() * mult;
                        double fb = pn.fiberPer100g() * mult;
                        sumKcal += k;
                        sumProt += p;
                        sumCarb += c;
                        sumFat += f;
                        sumFiber += fb;
                        matched++;
                        usedOff = true;
                        items.add(new IngredientNutrition(
                                ing.displayText(), grams, k, p, c, f, fb, "OFF: " + pn.productName()));
                        continue;
                    }
                } catch (Exception ignored) {
                    // Graceful offline/parse degradation: record as unmatched below.
                }
            }

            items.add(new IngredientNutrition(ing.displayText(), 0, 0, 0, 0, 0, 0, "Unmatched"));
        }

        return new RecipeNutritionSummary(
                servings,
                sumKcal / servings,
                sumProt / servings,
                sumCarb / servings,
                sumFat / servings,
                sumFiber / servings,
                sumKcal,
                matched,
                recipe.ingredients().size(),
                usedOff,
                List.copyOf(items),
                ATTRIBUTION_DISCLAIMER);
    }

    static double estimateGrams(Ingredient ing, double gramsPerCup, double gramsPerWhole) {
        if (ing == null || !ing.hasNumericQuantity()) {
            return 0.0;
        }
        double qty = ing.quantity();
        CookingUnit unit = ing.unit() == null ? CookingUnit.UNKNOWN : ing.unit();
        return switch (unit) {
            case GRAM -> qty;
            case KILOGRAM -> qty * 1000.0;
            case OUNCE -> qty * 28.3495;
            case POUND -> qty * 453.592;
            case MILLILITER, LITER -> (qty * unit.getBaseFactor()) * (gramsPerCup / CookingUnit.CUP.getBaseFactor());
            case CUP -> qty * gramsPerCup;
            case TABLESPOON -> qty * (gramsPerCup / 16.0);
            case TEASPOON -> qty * (gramsPerCup / 48.0);
            case FLUID_OUNCE -> qty * (gramsPerCup / 8.0);
            case PINCH -> qty * 0.5;
            case CLOVE -> qty * 5.0;
            case CAN -> qty * 400.0;
            case SLICE, BUNCH, LEAF, SPRIG, PACKET, WHOLE, UNKNOWN -> qty * gramsPerWhole;
        };
    }

    private Optional<RefEntry> matchLocalRef(String ingredientName) {
        if (ingredientName == null || ingredientName.isBlank()) {
            return Optional.empty();
        }
        String lower = ingredientName.toLowerCase(Locale.ROOT);
        return refEntries.stream()
                .filter(e -> lower.contains(e.keyword()))
                .max(Comparator.comparingInt(e -> e.keyword().length()));
    }

    private static List<RefEntry> loadRefEntries(InputStream stream) {
        if (stream == null) {
            LOG.warning("Nutrition reference stream was null.");
            return List.of();
        }
        List<RefEntry> entries = new ArrayList<>();
        try (InputStreamReader reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
            JsonElement root = JsonParser.parseReader(reader);
            if (!root.isJsonArray()) {
                return List.of();
            }
            for (JsonElement el : root.getAsJsonArray()) {
                if (!el.isJsonObject()) {
                    continue;
                }
                JsonObject obj = el.getAsJsonObject();
                String keyword = obj.get("keyword").getAsString().trim().toLowerCase(Locale.ROOT);
                entries.add(new RefEntry(
                        keyword,
                        obj.get("kcal").getAsDouble(),
                        obj.get("protein").getAsDouble(),
                        obj.get("carbs").getAsDouble(),
                        obj.get("fat").getAsDouble(),
                        obj.get("fiber").getAsDouble(),
                        obj.get("gramsPerCup").getAsDouble(),
                        obj.get("gramsPerWhole").getAsDouble()));
            }
        } catch (Exception ex) {
            LOG.warning("Failed parsing nutrition-ref.json: " + ex.getMessage());
        }
        return List.copyOf(entries);
    }
}
