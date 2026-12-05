package com.daypulse.cook;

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
        ingredients = ingredients == null ? List.of() : List.copyOf(ingredients);
        steps = steps == null ? List.of() : List.copyOf(steps);
    }

    public int totalMinutes() {
        int sum = prepMinutes + cookMinutes;
        if (sum > 0) {
            return sum;
        }
        return steps.stream().mapToInt(RecipeStep::durationMinutes).sum();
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
