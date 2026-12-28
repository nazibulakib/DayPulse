package com.daypulse.logic;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import com.daypulse.model.Ingredient;
import com.daypulse.model.Recipe;
import com.daypulse.model.RecipeStep;

class ConverterAndSubstituterTest {

    @Test
    void convertsOvenSettingsAndRecipeStepsToAirFryer() {
        AirFryerConverter.AirFryerResult result = AirFryerConverter.convert(400, false, 25);
        assertEquals(400, result.ovenTempF());
        assertEquals(375, result.airFryerTempF());
        assertEquals(190, result.airFryerTempC());
        assertEquals(20, result.airFryerMinutes());
        assertEquals(10, result.shakeAtMinute());
        assertTrue(result.summaryLine().contains("375 °F"));

        AirFryerConverter.AirFryerResult fromCelsius = AirFryerConverter.convert(200, true, 15);
        assertEquals(365, fromCelsius.airFryerTempF());
        assertEquals(185, fromCelsius.airFryerTempC());
        assertEquals(12, fromCelsius.airFryerMinutes());

        Recipe ovenRecipe = new Recipe(
                "r-oven", "Crispy Wings", "Chicken", "American", "", "", 4, 10, 30,
                List.of(IngredientParser.parseLine("2 lbs chicken wings")),
                List.of(
                        RecipeStep.fromInstruction(1, "Preheat oven to 400°F."),
                        RecipeStep.fromInstruction(2, "Roast for 30 minutes until crisp.")
                ),
                "Test");
        List<AirFryerConverter.AirFryerResult> converted = AirFryerConverter.convertRecipeSteps(ovenRecipe);
        assertEquals(1, converted.size());
        assertEquals(375, converted.get(0).airFryerTempF());
        assertEquals(24, converted.get(0).airFryerMinutes());
    }

    @Test
    void loadsSubstitutionsJsonAndScalesSwapsProportionally() {
        IngredientSubstituter sub = new IngredientSubstituter();
        assertTrue(sub.getSupportedTargets().size() >= 15);

        Ingredient butter = IngredientParser.parseLine("1 cup unsalted butter");
        List<IngredientSubstituter.SubstitutionOption> butterSwaps = sub.findSubstitutions(butter);
        assertFalse(butterSwaps.isEmpty());
        IngredientSubstituter.SubstitutionOption oilSwap = butterSwaps.stream()
                .filter(o -> o.tags().contains("Vegan"))
                .findFirst()
                .orElseThrow();
        assertEquals(0.75, oilSwap.multiplier(), 1e-6);
        assertTrue(oilSwap.scaledAmountPreview().contains("3/4 cup"));

        Ingredient garlic = IngredientParser.parseLine("4 cloves garlic");
        List<IngredientSubstituter.SubstitutionOption> garlicSwaps = sub.findSubstitutions(garlic);
        assertFalse(garlicSwaps.isEmpty());
        assertTrue(garlicSwaps.get(0).scaledAmountPreview().contains("1/2"));
    }
}
