package com.daypulse;

import com.daypulse.cook.OpenFoodFactsClient;
import com.daypulse.cook.Recipe;
import com.daypulse.cook.TheMealDbRecipeSource;
import com.daypulse.data.JsonStore;
import com.daypulse.data.SecretsStore;
import com.daypulse.data.Vault;
import com.daypulse.net.JdkHttpGateway;
import com.daypulse.read.FeedService;
import com.daypulse.read.FeedSourceConfig;
import com.daypulse.read.HeadlineItem;
import com.daypulse.read.WikipediaService;
import com.daypulse.sound.JamendoSource;
import com.daypulse.sound.Track;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.Clock;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Live network smoke tests covering TheMealDB, Open Food Facts, Wikipedia REST API,
 * RSS feeds, and optional Jamendo CC v3.0. Excluded from default offline {@code mvn test};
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
        Optional<OpenFoodFactsClient.ProductNutrition> oliveOil = client.lookupByIngredientName("olive oil");
        assertTrue(oliveOil.isPresent(), "Expected Open Food Facts result for olive oil");
        assertTrue(oliveOil.get().kcalPer100g() > 100);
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

    @Test
    void jamendoLiveSearchWhenClientIdPresent() throws Exception {
        JsonStore json = new JsonStore();
        SecretsStore secrets = new SecretsStore(Vault.defaultRoot(), json, Clock.systemUTC());
        Vault vault = new Vault(tempDir.resolve("jamendo"), json, Clock.systemUTC());
        JamendoSource source = new JamendoSource(new JdkHttpGateway(), secrets, vault);
        Assumptions.assumeTrue(source.hasClientId(), "Skipping live Jamendo test: no optional client ID configured");
        List<Track> tracks = source.search("", "chill", JamendoSource.JamendoSort.POPULAR);
        assertFalse(tracks.isEmpty());
    }
}
