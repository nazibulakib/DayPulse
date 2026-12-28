package com.daypulse.logic;

import java.util.ArrayList;
import java.util.List;
import com.daypulse.model.Ingredient;
import com.daypulse.model.Recipe;

/**
 * Scales recipe ingredients across target serving counts (1–12+) and converts
 * quantities cleanly between imperial and metric measurement systems.
 */
public final class RecipeScaler {

    private RecipeScaler() {
    }

    /**
     * Produces a scaled copy of {@code baseRecipe} for {@code targetServings}.
     */
    public static Recipe scale(Recipe baseRecipe, int targetServings, boolean metricUnits) {
        if (baseRecipe == null) {
            return null;
        }
        int clampedTarget = Math.max(1, Math.min(24, targetServings));
        double factor = (double) clampedTarget / Math.max(1, baseRecipe.servings());

        List<Ingredient> scaled = new ArrayList<>(baseRecipe.ingredients().size());
        for (Ingredient ing : baseRecipe.ingredients()) {
            Ingredient adjusted = scaleSingle(ing, factor);
            adjusted = IngredientParser.convertUnitSystem(adjusted, metricUnits);
            scaled.add(adjusted);
        }
        return baseRecipe.withScaledIngredients(clampedTarget, scaled);
    }

    public static Ingredient scaleSingle(Ingredient ingredient, double factor) {
        if (ingredient == null || !ingredient.hasNumericQuantity()) {
            return ingredient;
        }
        double nextQty = ingredient.quantity() * factor;
        return new Ingredient(
                ingredient.rawText(),
                nextQty,
                ingredient.unit(),
                ingredient.name(),
                ingredient.notes());
    }
}
