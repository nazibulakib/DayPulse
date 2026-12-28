package com.daypulse.model;

import java.util.List;

/**
 * Immutable CookShift domain entity normalized from TheMealDB, schema.org recipes,
 * or HTML heuristic extraction.
 */
public record Recipe(
        String id,
        String title,
        String category,
        String area,
        String sourceUrl,
        String imageUrl,
        int servings,
        int prepMinutes,
        int cookMinutes,
        List<Ingredient> ingredients,
        List<RecipeStep> steps,
        String attribution) {

    public Recipe {
        servings = Math.max(1, servings);
        prepMinutes = Math.max(0, prepMinutes);
        cookMinutes = Math.max(0, cookMinutes);
        if (ingredients == null) {
            ingredients = List.of();
        } else {
            ingredients = List.copyOf(ingredients);
        }
        if (steps == null) {
            steps = List.of();
        } else {
            steps = List.copyOf(steps);
        }
    }

    public int totalMinutes() {
        int sum = prepMinutes + cookMinutes;
        if (sum > 0) {
            return sum;
        }
        int total = 0;
        for (int i = 0; i < steps.size(); i++) {
            total += steps.get(i).durationMinutes();
        }
        return total;
    }

    public Recipe withScaledIngredients(int nextServings, List<Ingredient> nextIngredients) {
        return new Recipe(
                id,
                title,
                category,
                area,
                sourceUrl,
                imageUrl,
                Math.max(1, nextServings),
                prepMinutes,
                cookMinutes,
                nextIngredients,
                steps,
                attribution);
    }
}
