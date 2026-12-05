package com.daypulse.cook;

import com.daypulse.net.JdkHttpGateway;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

@Tag("live")
class RecipeScraperLiveTest {

    @Test
    void probesRealRecipeWebsitesAndReportsOutcomes() {
        RecipeScraper scraper = new RecipeScraper(new JdkHttpGateway());
        List<String> urls = List.of(
                "https://www.bbcgoodfood.com/recipes/classic-butter-chicken",
                "https://www.recipetineats.com/butter-chicken/",
                "https://www.loveandlemons.com/chickpea-curry/",
                "https://www.seriouseats.com/the-best-chili-recipe",
                "https://www.allrecipes.com/recipe/21014/good-old-fashioned-pancakes/"
        );

        int succeeded = 0;
        for (String url : urls) {
            try {
                Optional<Recipe> found = scraper.findByIdOrUrl(url);
                assertTrue(found.isPresent());
                Recipe r = found.get();
                System.out.printf("LIVE SCRAPE OK   | %s -> '%s' | servings=%d | ing=%d | steps=%d%n",
                        url, r.title(), r.servings(), r.ingredients().size(), r.steps().size());
                succeeded++;
            } catch (Exception ex) {
                System.out.printf("LIVE SCRAPE FAIL | %s -> %s: %s%n",
                        url, ex.getClass().getSimpleName(), ex.getMessage());
            }
        }
        assertTrue(succeeded >= 3, "Expected at least 3 live sites to scrape cleanly; got " + succeeded);
    }
}
