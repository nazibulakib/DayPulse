package com.daypulse.logic;

import com.daypulse.io.JsonStore;
import com.daypulse.io.Vault;
import com.daypulse.fetcher.FakeHttpGateway;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import com.daypulse.fetcher.OpenFoodFactsClient;
import com.daypulse.model.Recipe;
import com.daypulse.model.RecipeStep;

class NutritionServiceTest {

    @TempDir
    Path tempDir;

    @Test
    void estimatesPerServingMacrosOfflineFromStapleTable() {
        NutritionService service = new NutritionService(null);
        Recipe pancakes = new Recipe(
                "r-pancakes",
                "Simple Pancakes",
                "Breakfast",
                "American",
                "",
                "",
                4,
                5,
                15,
                List.of(
                        IngredientParser.parseLine("1 cup all-purpose flour"), // ~120g -> ~436.8 kcal
                        IngredientParser.parseLine("1 cup milk"),              // ~244g -> ~148.8 kcal
                        IngredientParser.parseLine("1 whole egg"),             // ~50g -> ~71.5 kcal
                        IngredientParser.parseLine("2 tbsp butter")            // ~28.4g -> ~203.5 kcal
                ),
                List.of(RecipeStep.fromInstruction(1, "Mix and griddle for 10 minutes.")),
                "Test");

        NutritionService.RecipeNutritionSummary summary = service.estimate(pancakes, false);
        assertEquals(4, summary.servings());
        assertEquals(4, summary.matchedCount());
        assertFalse(summary.usedOpenFoodFacts());
        // Total kcal ~860 -> per serving ~215 kcal
        assertTrue(summary.perServingKcal() > 190 && summary.perServingKcal() < 245,
                "Unexpected perServingKcal: " + summary.perServingKcal());
        assertTrue(summary.perServingProteinG() > 5.0);
        assertTrue(summary.perServingCarbsG() > 20.0);
        assertTrue(summary.perServingFatG() > 6.0);
        assertTrue(summary.disclaimer().contains("Open Food Facts (ODbL)"));
    }

    @Test
    void parsesOpenFoodFactsFixturesAndEnrichesUnmatchedIngredients() throws Exception {
        String offSearch = Files.readString(
                Path.of("src/test/resources/fixtures/cookshift/off-olive-oil.json"), StandardCharsets.UTF_8);
        String offProduct = Files.readString(
                Path.of("src/test/resources/fixtures/cookshift/off-product.json"), StandardCharsets.UTF_8);

        OpenFoodFactsClient.ProductNutrition parsedSearch = OpenFoodFactsClient.parseSearchResponse(offSearch);
        assertNotNull(parsedSearch);
        assertEquals("Oat Oat Oat Barista Edition", parsedSearch.productName());
        assertEquals(60.0, parsedSearch.kcalPer100g(), 1e-6);

        OpenFoodFactsClient.ProductNutrition parsedProd = OpenFoodFactsClient.parseProductV2Response(offProduct);
        assertNotNull(parsedProd);
        assertEquals("Nutella", parsedProd.productName());
        assertEquals(539.0, parsedProd.kcalPer100g(), 1e-6);

        Clock clock = Clock.fixed(Instant.parse("2026-12-05T13:00:00Z"), ZoneOffset.UTC);
        Vault vault = new Vault(tempDir, new JsonStore(), clock);
        FakeHttpGateway http = new FakeHttpGateway();
        http.stubOk(
                "https://search.openfoodfacts.org/search?q=tahini+bar&page_size=3&fields=code,product_name,product_name_en,nutriments",
                offSearch);

        OpenFoodFactsClient client = new OpenFoodFactsClient(http, vault);
        NutritionService service = new NutritionService(client);
        Recipe customRecipe = new Recipe(
                "r-custom",
                "Snack Bowl",
                "Snack",
                "Global",
                "",
                "",
                2,
                5,
                0,
                List.of(IngredientParser.parseLine("100 g tahini bar")),
                List.of(RecipeStep.fromInstruction(1, "Serve immediately.")),
                "Test");

        NutritionService.RecipeNutritionSummary enriched = service.estimate(customRecipe, true);
        assertTrue(enriched.usedOpenFoodFacts());
        assertEquals(1, enriched.matchedCount());
        assertEquals(30.0, enriched.perServingKcal(), 1e-3);
    }
}
