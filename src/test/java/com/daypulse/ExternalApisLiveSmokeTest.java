package com.daypulse;

import com.daypulse.fetcher.OpenFoodFactsClient;
import com.daypulse.model.Recipe;
import com.daypulse.fetcher.TheMealDbRecipeSource;
import com.daypulse.io.JsonStore;
import com.daypulse.io.Vault;
import com.daypulse.fetcher.JdkHttpGateway;
import com.daypulse.fetcher.FeedService;
import com.daypulse.model.FeedSourceConfig;
import com.daypulse.model.HeadlineItem;
import com.daypulse.fetcher.WikipediaService;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.Clock;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Live network smoke tests covering TheMealDB, Open Food Facts, Wikipedia REST API,
 * and RSS feeds. Excluded from default offline {@code mvn test};
 * invoke explicitly via {@code mvn test -Dtest.excludedGroups=none}.
 */
@Tag("live")
class ExternalApisLiveSmokeTest {

    @TempDir
    Path tempDir;

    @Test
    void theMealDbLiveSearchReturnsRecipes() throws Exception {
        Vault vault = new Vault(tempDir.resolve("mealdb"), new JsonStore(), Clock.systemUTC());
        TheMealDbRecipeSource source = new TheMealDbRecipeSource(new JdkHttpGateway(), vault);
        List<Recipe> recipes = source.search("Arrabiata");
        assertFalse(recipes.isEmpty());
        assertFalse(recipes.get(0).ingredients().isEmpty());
    }

    @Test
    void openFoodFactsLiveLookupReturnsNutrition() throws Exception {
        Vault vault = new Vault(tempDir.resolve("off"), new JsonStore(), Clock.systemUTC());
        OpenFoodFactsClient client = new OpenFoodFactsClient(new JdkHttpGateway(), vault);
        OpenFoodFactsClient.ProductNutrition oliveOil = client.lookupByIngredientName("olive oil");
        assertNotNull(oliveOil, "Expected Open Food Facts result for olive oil");
        assertTrue(oliveOil.kcalPer100g() > 100);
    }

    @Test
    void wikipediaRestLiveSummaryReturnsDhaka() throws Exception {
        Vault vault = new Vault(tempDir.resolve("wiki"), new JsonStore(), Clock.systemUTC());
        WikipediaService wiki = new WikipediaService(new JdkHttpGateway(), vault);
        WikipediaService.WikiSummary sum = wiki.lookupSummary("Dhaka");
        assertEquals(WikipediaService.SummaryStatus.STANDARD, sum.status());
        assertFalse(sum.extract().isBlank());
    }

    @Test
    void rssLiveFeedParsesHeadlines() throws Exception {
        Vault vault = new Vault(tempDir.resolve("rss"), new JsonStore(), Clock.systemUTC());
        FeedService feedService = new FeedService(new JdkHttpGateway(), vault);
        List<FeedSourceConfig> configs = feedService.loadFeedConfigs();
        assertFalse(configs.isEmpty());
        List<HeadlineItem> bbc = feedService.fetchFeed(configs.stream()
                .filter(c -> c.url().contains("bbci.co.uk"))
                .findFirst()
                .orElse(configs.get(0)));
        assertFalse(bbc.isEmpty(), "Expected live RSS items");
    }
}
