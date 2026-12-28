package com.daypulse.logic;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import com.daypulse.model.CookingUnit;
import com.daypulse.model.Ingredient;
import com.daypulse.model.Recipe;
import com.daypulse.model.RecipeStep;

class IngredientParserAndScalerTest {

    @Test
    void parsesFractionsMixedNumbersUnicodeGluedUnitsAndNotes() {
        Ingredient mixed = IngredientParser.parseLine("1 1/2 cups all-purpose flour, sifted");
        assertEquals(1.5, mixed.quantity(), 1e-6);
        assertEquals(CookingUnit.CUP, mixed.unit());
        assertEquals("all-purpose flour", mixed.name());
        assertEquals("sifted", mixed.notes());
        assertEquals("1 1/2 cups all-purpose flour (sifted)", mixed.displayText());

        Ingredient unicode = IngredientParser.parseLine("1½ tsp baking powder (fresh)");
        assertEquals(1.5, unicode.quantity(), 1e-6);
        assertEquals(CookingUnit.TEASPOON, unicode.unit());
        assertEquals("baking powder", unicode.name());
        assertEquals("fresh", unicode.notes());

        Ingredient halfChar = IngredientParser.parseLine("⅓ cup honey");
        assertEquals(1.0 / 3.0, halfChar.quantity(), 1e-4);
        assertEquals(CookingUnit.CUP, halfChar.unit());
        assertEquals("1/3 cup honey", halfChar.displayText());

        Ingredient gluedMetric = IngredientParser.parseLine("200g chicken thighs");
        assertEquals(200.0, gluedMetric.quantity(), 1e-6);
        assertEquals(CookingUnit.GRAM, gluedMetric.unit());
        assertEquals("chicken thighs", gluedMetric.name());

        Ingredient canned = IngredientParser.parseLine("1 (14 ounce) can crushed tomatoes");
        assertEquals(1.0, canned.quantity(), 1e-6);
        assertEquals(CookingUnit.CAN, canned.unit());
        assertEquals("crushed tomatoes", canned.name());
        assertEquals("14 ounce", canned.notes());

        Ingredient toTaste = IngredientParser.parseLine("kosher salt to taste");
        assertFalse(toTaste.hasNumericQuantity());
        assertEquals("kosher salt", toTaste.name());
        assertEquals("to taste", toTaste.notes());
    }

    @Test
    void scalesServingsProportionallyAndTogglesMetricImperial() {
        Recipe base = new Recipe(
                "r1",
                "Garlic Butter Pasta",
                "Pasta",
                "Italian",
                "",
                "",
                4,
                10,
                15,
                List.of(
                        IngredientParser.parseLine("1/2 cup milk"),
                        IngredientParser.parseLine("1 1/2 cups flour"),
                        IngredientParser.parseLine("2 tbsp butter"),
                        IngredientParser.parseLine("salt to taste")
                ),
                List.of(RecipeStep.fromInstruction(1, "Mix and simmer for 10 minutes.")),
                "Test");

        Recipe doubled = RecipeScaler.scale(base, 8, false);
        assertEquals(8, doubled.servings());
        assertEquals(1.0, doubled.ingredients().get(0).quantity(), 1e-6);
        assertEquals("1 cup milk", doubled.ingredients().get(0).displayText());
        assertEquals(3.0, doubled.ingredients().get(1).quantity(), 1e-6);
        assertEquals(4.0, doubled.ingredients().get(2).quantity(), 1e-6);
        assertFalse(doubled.ingredients().get(3).hasNumericQuantity());

        Recipe metricSingle = RecipeScaler.scale(base, 2, true);
        assertEquals(2, metricSingle.servings());
        // 0.25 cup milk -> ~59 ml
        assertEquals(CookingUnit.MILLILITER, metricSingle.ingredients().get(0).unit());
        assertTrue(metricSingle.ingredients().get(0).quantity() > 55 && metricSingle.ingredients().get(0).quantity() < 62);
        // flour converts to grams (dry density)
        assertEquals(CookingUnit.GRAM, metricSingle.ingredients().get(1).unit());
        assertTrue(metricSingle.ingredients().get(1).quantity() > 85 && metricSingle.ingredients().get(1).quantity() < 95);
    }
}
