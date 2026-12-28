package com.daypulse.fetcher;

import com.daypulse.exception.ParseFailedException;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;
import com.daypulse.model.Recipe;

class RecipeScraperTest {

    @Test
    void extractsAllRecipesBbcGoodFoodAndRecipeTinEatsJsonLd() throws Exception {
        RecipeScraper scraper = new RecipeScraper(new FakeHttpGateway());

        String allRecipesHtml = Files.readString(
                Path.of("src/test/resources/fixtures/cookshift/allrecipes-pancakes.html"), StandardCharsets.UTF_8);
        Recipe pancakes = scraper.parseHtml("https://www.allrecipes.com/recipe/21014/good-old-fashioned-pancakes/", allRecipesHtml);
        assertEquals("Good Old-Fashioned Pancakes", pancakes.title());
        assertEquals(8, pancakes.servings());
        assertEquals(5, pancakes.prepMinutes());
        assertEquals(15, pancakes.cookMinutes());
        assertFalse(pancakes.ingredients().isEmpty());
        assertFalse(pancakes.steps().isEmpty());

        String bbcHtml = Files.readString(
                Path.of("src/test/resources/fixtures/cookshift/bbcgoodfood-butter-chicken.html"), StandardCharsets.UTF_8);
        Recipe bbcButterChicken = scraper.parseHtml("https://www.bbcgoodfood.com/recipes/classic-butter-chicken", bbcHtml);
        assertTrue(bbcButterChicken.title().toLowerCase().contains("butter chicken"));
        assertEquals(6, bbcButterChicken.servings());
        assertEquals(45, bbcButterChicken.prepMinutes());
        assertEquals(50, bbcButterChicken.cookMinutes());
        assertFalse(bbcButterChicken.ingredients().isEmpty());

        String rteHtml = Files.readString(
                Path.of("src/test/resources/fixtures/cookshift/recipetineats-butter-chicken.html"), StandardCharsets.UTF_8);
        Recipe rteButterChicken = scraper.parseHtml("https://www.recipetineats.com/butter-chicken/", rteHtml);
        assertEquals(3, rteButterChicken.servings());
        assertEquals(10, rteButterChicken.prepMinutes());
        assertEquals(25, rteButterChicken.cookMinutes());
    }

    @Test
    void handlesGraphAndHowToSectionStructures() throws Exception {
        String graphHtml = """
                <html><head><title>Baked Ziti</title>
                <script type="application/ld+json">
                {
                  "@context": "https://schema.org",
                  "@graph": [
                    { "@type": "WebPage", "name": "Ignored WebPage" },
                    {
                      "@type": "Recipe",
                      "name": "Oven Roasted Garlic Chicken",
                      "recipeYield": "4 servings",
                      "prepTime": "PT15M",
                      "cookTime": "PT35M",
                      "recipeIngredient": ["1 1/2 lbs chicken thighs", "2 tbsp olive oil"],
                      "recipeInstructions": [
                        {
                          "@type": "HowToSection",
                          "name": "Roast",
                          "itemListElement": [
                            { "@type": "HowToStep", "text": "Preheat oven to 400 degrees F." },
                            { "@type": "HowToStep", "text": "Roast for 30 minutes until golden." }
                          ]
                        }
                      ]
                    }
                  ]
                }
                </script></head><body></body></html>
                """;
        RecipeScraper scraper = new RecipeScraper(new FakeHttpGateway());
        Recipe r = scraper.parseHtml("https://example.org/chicken", graphHtml);
        assertEquals("Oven Roasted Garlic Chicken", r.title());
        assertEquals(4, r.servings());
        assertEquals(2, r.ingredients().size());
        assertEquals(2, r.steps().size());
        assertEquals(400.0, r.steps().get(0).ovenTempValue());
        assertFalse(r.steps().get(0).celsius());
        assertEquals(30, r.steps().get(1).durationMinutes());
    }

    @Test
    void fallsBackToHeuristicHtmlExtractionAndRejectsPaywallsClearly() throws Exception {
        String plainHtml = """
                <html><body>
                <nav><a href="/">Home</a></nav>
                <h1>Simple Dal Tadka</h1>
                <ul class="ingredients-list">
                  <li>1 cup red lentils</li>
                  <li>2 tablespoons ghee</li>
                  <li>3 cloves garlic</li>
                </ul>
                <ol class="instructions-list">
                  <li>Rinse lentils and boil for 15 minutes until soft.</li>
                  <li>Sizzle garlic in ghee for 2 minutes and spoon over dal.</li>
                </ol>
                <footer>Copyright</footer>
                </body></html>
                """;
        RecipeScraper scraper = new RecipeScraper(new FakeHttpGateway());
        Recipe dal = scraper.parseHtml("https://homecook.example/dal", plainHtml);
        assertEquals("Simple Dal Tadka", dal.title());
        assertEquals(3, dal.ingredients().size());
        assertEquals(2, dal.steps().size());

        FakeHttpGateway http = new FakeHttpGateway();
        http.stubStatus("https://paywall.example/recipe", 403, "Forbidden");
        RecipeScraper gatedScraper = new RecipeScraper(http);
        ParseFailedException ex = assertThrows(ParseFailedException.class,
                () -> gatedScraper.findByIdOrUrl("https://paywall.example/recipe"));
        assertTrue(ex.getMessage().contains("403"));
    }
}
