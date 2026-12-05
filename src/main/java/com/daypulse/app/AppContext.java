package com.daypulse.app;

import com.daypulse.cook.IngredientSubstituter;
import com.daypulse.cook.NutritionService;
import com.daypulse.cook.OpenFoodFactsClient;
import com.daypulse.cook.RecipeScraper;
import com.daypulse.cook.TheMealDbRecipeSource;
import com.daypulse.core.AppEventBus;
import com.daypulse.core.CityLocation;
import com.daypulse.core.DayPulseEvent;
import com.daypulse.core.DemoOverrides;
import com.daypulse.core.MotionSettings;
import com.daypulse.core.Settings;
import com.daypulse.core.StreakTracker;
import com.daypulse.core.ThemeMode;
import com.daypulse.data.JsonStore;
import com.daypulse.data.SecretsStore;
import com.daypulse.data.Vault;
import com.daypulse.net.HttpGateway;
import com.daypulse.net.JdkHttpGateway;
import com.daypulse.read.ArticleExtractor;
import com.daypulse.read.FeedService;
import com.daypulse.read.LanguageAnalyzer;
import com.daypulse.read.WikipediaService;
import com.daypulse.sound.ArtworkCache;
import com.daypulse.sound.AudioBackend;
import com.daypulse.sound.FakeAudioBackend;
import com.daypulse.sound.JamendoSource;
import com.daypulse.sound.JavaFxAudioBackend;
import com.daypulse.sound.LocalLibrarySource;
import com.daypulse.sound.MoodMapper;
import com.daypulse.sound.PlayerEngine;
import com.daypulse.sound.PlayerStateStore;
import com.daypulse.sound.PlaylistStore;
import com.daypulse.sound.RadioBrowserSource;
import com.daypulse.sound.WeatherMoodMapper;
import javafx.application.Platform;
import com.daypulse.util.AppLogging;
import com.daypulse.util.TimeUtil;
import com.daypulse.util.VaultException;
import com.daypulse.vitality.BeverageCatalog;
import com.daypulse.vitality.CaffeineModel;
import com.daypulse.weather.CachedWeatherProvider;
import com.daypulse.weather.CommuteAdvisor;
import com.daypulse.weather.GeocodingService;
import com.daypulse.weather.OpenMeteoWeatherProvider;
import com.daypulse.weather.WeatherProvider;
import com.daypulse.weather.WeatherSnapshot;

import java.nio.file.Path;
import java.time.Clock;
import java.time.LocalTime;
import java.util.Objects;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Dependency-injection composition root for DayPulse services and shared state.
 * Holds no static mutable state; every service receives its collaborators via constructor.
 */
public final class AppContext {

    private static final Logger LOG = Logger.getLogger(AppContext.class.getName());

    private final Clock clock;
    private final JsonStore jsonStore;
    private final Vault vault;
    private final SecretsStore secretsStore;
    private final AppEventBus eventBus;
    private final HttpGateway httpGateway;
    private final MotionSettings motionSettings;
    private final StreakTracker streakTracker;
    private final WeatherProvider weatherProvider;
    private final GeocodingService geocodingService;
    private final CommuteAdvisor commuteAdvisor;
    private final MoodMapper moodMapper;
    private final CaffeineModel caffeineModel;
    private final BeverageCatalog beverageCatalog;
    private final LocalLibrarySource localLibrarySource;
    private final RadioBrowserSource radioBrowserSource;
    private final JamendoSource jamendoSource;
    private final PlaylistStore playlistStore;
    private final ArtworkCache artworkCache;
    private final PlayerEngine playerEngine;
    private final TheMealDbRecipeSource mealDbRecipeSource;
    private final RecipeScraper recipeScraper;
    private final IngredientSubstituter ingredientSubstituter;
    private final OpenFoodFactsClient openFoodFactsClient;
    private final NutritionService nutritionService;
    private final FeedService feedService;
    private final ArticleExtractor articleExtractor;
    private final LanguageAnalyzer languageAnalyzer;
    private final WikipediaService wikipediaService;

    private Settings settings;
    private DemoOverrides demoOverrides = DemoOverrides.none();
    private LocalTime latestSunrise;
    private LocalTime latestSunset;
    private WeatherSnapshot latestWeatherSnapshot;

    public AppContext(
            Clock clock,
            Vault vault,
            JsonStore jsonStore,
            SecretsStore secretsStore,
            AppEventBus eventBus,
            HttpGateway httpGateway) {
        this.clock = Objects.requireNonNull(clock, "clock must not be null");
        this.vault = Objects.requireNonNull(vault, "vault must not be null");
        this.jsonStore = Objects.requireNonNull(jsonStore, "jsonStore must not be null");
        this.secretsStore = Objects.requireNonNull(secretsStore, "secretsStore must not be null");
        this.eventBus = Objects.requireNonNull(eventBus, "eventBus must not be null");
        this.httpGateway = Objects.requireNonNull(httpGateway, "httpGateway must not be null");

        this.settings = vault.loadSettings();
        this.motionSettings = new MotionSettings();
        this.motionSettings.setReduceMotion(this.settings.reduceMotion());

        this.streakTracker = new StreakTracker(
                vault,
                eventBus,
                clock,
                () -> this.settings.city().zoneId());

        this.weatherProvider = new CachedWeatherProvider(
                new OpenMeteoWeatherProvider(httpGateway, clock),
                vault,
                clock);
        this.geocodingService = new GeocodingService(httpGateway);
        this.commuteAdvisor = new CommuteAdvisor();
        this.moodMapper = new WeatherMoodMapper();
        this.caffeineModel = new CaffeineModel();
        this.beverageCatalog = new BeverageCatalog(vault.getRoot());
        this.localLibrarySource = new LocalLibrarySource(() -> getSettings().musicFolders());
        this.radioBrowserSource = new RadioBrowserSource(httpGateway, vault);
        this.jamendoSource = new JamendoSource(httpGateway, secretsStore, vault);
        this.playlistStore = new PlaylistStore(vault);
        this.artworkCache = new ArtworkCache(httpGateway, vault);
        this.mealDbRecipeSource = new TheMealDbRecipeSource(httpGateway, vault);
        this.recipeScraper = new RecipeScraper(httpGateway);
        this.ingredientSubstituter = new IngredientSubstituter();
        this.openFoodFactsClient = new OpenFoodFactsClient(httpGateway, vault);
        this.nutritionService = new NutritionService(this.openFoodFactsClient);
        this.feedService = new FeedService(httpGateway, vault);
        this.articleExtractor = new ArticleExtractor(httpGateway, vault);
        this.languageAnalyzer = new LanguageAnalyzer();
        this.wikipediaService = new WikipediaService(httpGateway, vault);
        AudioBackend audioBackend = createAudioBackend();
        this.playerEngine = new PlayerEngine(
                audioBackend,
                eventBus,
                clock,
                new PlayerStateStore(vault, jsonStore),
                Platform::runLater);
        this.playerEngine.setRadioClickNotifier(this.radioBrowserSource);

        this.eventBus.subscribe(DayPulseEvent.WeatherUpdated.class, event -> {
            this.latestSunrise = event.sunrise();
            this.latestSunset = event.sunset();
        });
    }

    /**
     * Builds the default production context rooted at {@code ~/.daypulse}.
     */
    public static AppContext createDefault() {
        Clock clock = Clock.systemDefaultZone();
        Path root = Vault.defaultRoot();
        AppLogging.configure(root.resolve("logs"));
        JsonStore jsonStore = new JsonStore();
        Vault vault = new Vault(root, jsonStore, clock);
        SecretsStore secrets = new SecretsStore(root, jsonStore, clock);
        AppEventBus bus = new AppEventBus();
        HttpGateway gateway = new JdkHttpGateway();
        return new AppContext(clock, vault, jsonStore, secrets, bus, gateway);
    }

    public Clock getClock() {
        return clock;
    }

    public Vault getVault() {
        return vault;
    }

    public JsonStore getJsonStore() {
        return jsonStore;
    }

    public SecretsStore getSecretsStore() {
        return secretsStore;
    }

    public AppEventBus getEventBus() {
        return eventBus;
    }

    public HttpGateway getHttpGateway() {
        return httpGateway;
    }

    public MotionSettings getMotionSettings() {
        return motionSettings;
    }

    public StreakTracker getStreakTracker() {
        return streakTracker;
    }

    public WeatherProvider getWeatherProvider() {
        return weatherProvider;
    }

    public GeocodingService getGeocodingService() {
        return geocodingService;
    }

    public CommuteAdvisor getCommuteAdvisor() {
        return commuteAdvisor;
    }

    public MoodMapper getMoodMapper() {
        return moodMapper;
    }

    public CaffeineModel getCaffeineModel() {
        return caffeineModel;
    }

    public BeverageCatalog getBeverageCatalog() {
        return beverageCatalog;
    }

    public LocalLibrarySource getLocalLibrarySource() {
        return localLibrarySource;
    }

    public RadioBrowserSource getRadioBrowserSource() {
        return radioBrowserSource;
    }

    public JamendoSource getJamendoSource() {
        return jamendoSource;
    }

    public PlaylistStore getPlaylistStore() {
        return playlistStore;
    }

    public ArtworkCache getArtworkCache() {
        return artworkCache;
    }

    public TheMealDbRecipeSource getMealDbRecipeSource() {
        return mealDbRecipeSource;
    }

    public RecipeScraper getRecipeScraper() {
        return recipeScraper;
    }

    public IngredientSubstituter getIngredientSubstituter() {
        return ingredientSubstituter;
    }

    public OpenFoodFactsClient getOpenFoodFactsClient() {
        return openFoodFactsClient;
    }

    public NutritionService getNutritionService() {
        return nutritionService;
    }

    public FeedService getFeedService() {
        return feedService;
    }

    public ArticleExtractor getArticleExtractor() {
        return articleExtractor;
    }

    public LanguageAnalyzer getLanguageAnalyzer() {
        return languageAnalyzer;
    }

    public WikipediaService getWikipediaService() {
        return wikipediaService;
    }

    public PlayerEngine getPlayerEngine() {
        return playerEngine;
    }

    private static AudioBackend createAudioBackend() {
        try {
            return new JavaFxAudioBackend();
        } catch (Throwable ex) {
            LOG.log(Level.WARNING, "JavaFX AudioBackend unavailable; falling back to silent stub", ex);
            return new FakeAudioBackend();
        }
    }

    public synchronized LocalTime getLatestSunrise() {
        return latestSunrise;
    }

    public synchronized LocalTime getLatestSunset() {
        return latestSunset;
    }

    public synchronized WeatherSnapshot getLatestWeatherSnapshot() {
        return latestWeatherSnapshot;
    }

    public synchronized void setLatestWeatherSnapshot(WeatherSnapshot snapshot) {
        this.latestWeatherSnapshot = snapshot;
        if (snapshot != null) {
            this.latestSunrise = snapshot.sunrise();
            this.latestSunset = snapshot.sunset();
        }
    }

    public synchronized Settings getSettings() {
        return settings;
    }

    public synchronized DemoOverrides getDemoOverrides() {
        return demoOverrides;
    }

    public synchronized void updateSettings(Settings updated) {
        Settings clean = updated.sanitized();
        this.settings = clean;
        this.motionSettings.setReduceMotion(clean.reduceMotion());
        try {
            vault.saveSettings(clean);
        } catch (VaultException ex) {
            LOG.log(Level.WARNING, "Failed saving settings to vault", ex);
        }
        eventBus.publish(new DayPulseEvent.SettingsChanged(clock.instant(), clean));
    }

    public synchronized void updateDemoOverrides(DemoOverrides updated) {
        DemoOverrides clean = updated != null ? updated : DemoOverrides.none();
        this.demoOverrides = clean;
        httpGateway.setSimulatedOffline(clean.simulateOffline());
        eventBus.publish(new DayPulseEvent.DemoOverridesChanged(clock.instant(), clean));
    }

    public ThemeMode resolveActiveThemeMode() {
        Settings current = getSettings();
        DemoOverrides overrides = getDemoOverrides();
        if (current.themePreference() == com.daypulse.core.ThemePreference.AUTO
                && overrides.timeOfDay() != DemoOverrides.TimeOfDayOverride.LIVE) {
            return switch (overrides.timeOfDay()) {
                case DAY, GOLDEN_HOUR -> ThemeMode.LIGHT;
                case DAWN, DUSK, NIGHT -> ThemeMode.DARK;
                case LIVE -> ThemeMode.DARK;
            };
        }
        CityLocation city = current.city();
        LocalTime cityNow = TimeUtil.nowInZone(clock, city.zoneId()).toLocalTime();
        return current.themePreference().resolve(cityNow, latestSunrise, latestSunset);
    }

    public int clearAllCaches() {
        return vault.clearAllCaches();
    }
}
