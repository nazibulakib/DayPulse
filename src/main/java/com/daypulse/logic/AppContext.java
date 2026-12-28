package com.daypulse.logic;

import com.daypulse.fetcher.OpenFoodFactsClient;
import com.daypulse.fetcher.RecipeScraper;
import com.daypulse.fetcher.TheMealDbRecipeSource;
import com.daypulse.model.CityLocation;
import com.daypulse.interfaces.DayPulseEvent;
import com.daypulse.model.DemoOverrides;
import com.daypulse.model.MotionSettings;
import com.daypulse.model.Settings;
import com.daypulse.model.ThemeMode;
import com.daypulse.io.JsonStore;
import com.daypulse.io.Vault;
import com.daypulse.interfaces.HttpGateway;
import com.daypulse.fetcher.JdkHttpGateway;
import com.daypulse.fetcher.ArticleExtractor;
import com.daypulse.fetcher.FeedService;
import com.daypulse.fetcher.WikipediaService;
import com.daypulse.fetcher.ArtworkCache;
import com.daypulse.interfaces.AudioBackend;
import com.daypulse.fetcher.CuratedStationSource;
import com.daypulse.interfaces.MoodMapper;
import com.daypulse.io.PlayerStateStore;
import com.daypulse.fetcher.RadioBrowserSource;
import com.daypulse.model.Station;
import com.daypulse.io.StationVaultStore;
import com.daypulse.ui.Motion;
import com.daypulse.io.AppLogging;
import com.daypulse.exception.VaultException;
import com.daypulse.fetcher.CachedWeatherProvider;
import com.daypulse.fetcher.GeocodingService;
import com.daypulse.fetcher.OpenMeteoWeatherProvider;
import com.daypulse.interfaces.WeatherProvider;
import com.daypulse.model.WeatherSnapshot;
import javafx.application.Platform;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.LocalTime;
import java.util.Locale;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Dependency-injection composition root for DayPulse services and shared state.
 * Holds no static mutable state and requires zero external API keys.
 */
public final class AppContext {

    private static final Logger LOG = Logger.getLogger(AppContext.class.getName());

    private final Clock clock;
    private final JsonStore jsonStore;
    private final Vault vault;
    private final AppEventBus eventBus;
    private final HttpGateway httpGateway;
    private final MotionSettings motionSettings;
    private final StreakTracker streakTracker;
    private final WeatherProvider weatherProvider;
    private final GeocodingService geocodingService;
    private final CommuteAdvisor commuteAdvisor;
    private final MoodMapper moodMapper;
    private final RadioBrowserSource radioBrowserSource;
    private final CuratedStationSource curatedStationSource;
    private final StationVaultStore stationVaultStore;
    private final ArtworkCache artworkCache;
    private final PlayerEngine playerEngine;
    private final TheMealDbRecipeSource mealDbRecipeSource;
    private final RecipeScraper recipeScraper;
    private final IngredientSubstituter ingredientSubstituter;
    private final OpenFoodFactsClient openFoodFactsClient;
    private final NutritionService nutritionService;
    private final FeedService feedService;
    private final ArticleExtractor articleExtractor;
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
            AppEventBus eventBus,
            HttpGateway httpGateway) {
        if (clock == null) {
            throw new IllegalArgumentException("clock must not be null");
        }
        if (vault == null) {
            throw new IllegalArgumentException("vault must not be null");
        }
        if (jsonStore == null) {
            throw new IllegalArgumentException("jsonStore must not be null");
        }
        if (eventBus == null) {
            throw new IllegalArgumentException("eventBus must not be null");
        }
        if (httpGateway == null) {
            throw new IllegalArgumentException("httpGateway must not be null");
        }
        this.clock = clock;
        this.vault = vault;
        this.jsonStore = jsonStore;
        this.eventBus = eventBus;
        this.httpGateway = httpGateway;

        this.settings = vault.loadSettings();
        this.motionSettings = new MotionSettings();
        this.motionSettings.setReduceMotion(this.settings.reduceMotion());
        Motion.setReduceMotion(this.settings.reduceMotion());

        this.streakTracker = new StreakTracker(
                vault,
                eventBus,
                clock,
                new java.util.function.Supplier<String>() {
                    @Override
                    public String get() {
                        return settings.city().zoneId();
                    }
                });

        this.weatherProvider = new CachedWeatherProvider(
                new OpenMeteoWeatherProvider(httpGateway, clock),
                vault,
                clock);
        this.geocodingService = new GeocodingService(httpGateway);
        this.commuteAdvisor = new CommuteAdvisor();
        this.moodMapper = new WeatherMoodMapper();
        this.radioBrowserSource = new RadioBrowserSource(httpGateway, vault);
        this.curatedStationSource = new CuratedStationSource();
        this.stationVaultStore = new StationVaultStore(vault);
        this.artworkCache = new ArtworkCache(httpGateway, vault);
        this.mealDbRecipeSource = new TheMealDbRecipeSource(httpGateway, vault);
        this.recipeScraper = new RecipeScraper(httpGateway);
        this.ingredientSubstituter = new IngredientSubstituter();
        this.openFoodFactsClient = new OpenFoodFactsClient(httpGateway, vault);
        this.nutritionService = new NutritionService(this.openFoodFactsClient);
        this.feedService = new FeedService(httpGateway, vault);
        this.articleExtractor = new ArticleExtractor(httpGateway, vault);
        this.wikipediaService = new WikipediaService(httpGateway, vault);

        AudioBackend audioBackend = createAudioBackend();
        this.playerEngine = new PlayerEngine(
                audioBackend,
                eventBus,
                clock,
                new PlayerStateStore(vault, jsonStore),
                new java.util.function.Consumer<Runnable>() {
                    @Override
                    public void accept(Runnable task) {
                        Platform.runLater(task);
                    }
                });
        this.playerEngine.setRadioClickNotifier(this.radioBrowserSource);
        this.playerEngine.setStationVaultStore(this.stationVaultStore);

        this.eventBus.subscribe(
                DayPulseEvent.WeatherUpdated.class,
                new java.util.function.Consumer<DayPulseEvent.WeatherUpdated>() {
                    @Override
                    public void accept(DayPulseEvent.WeatherUpdated event) {
                        latestSunrise = event.sunrise();
                        latestSunset = event.sunset();
                    }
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
        AppEventBus bus = new AppEventBus();
        HttpGateway gateway = new JdkHttpGateway();
        return new AppContext(clock, vault, jsonStore, bus, gateway);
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

    public RadioBrowserSource getRadioBrowserSource() {
        return radioBrowserSource;
    }

    public CuratedStationSource getCuratedStationSource() {
        return curatedStationSource;
    }

    public StationVaultStore getStationVaultStore() {
        return stationVaultStore;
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

    public WikipediaService getWikipediaService() {
        return wikipediaService;
    }

    public PlayerEngine getPlayerEngine() {
        return playerEngine;
    }

    private static AudioBackend createAudioBackend() {
        String osName = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        if (osName.contains("mac") && Files.isExecutable(Path.of("/usr/bin/osascript"))) {
            return new MacAvAudioBackend();
        }
        try {
            return new JavaFxAudioBackend();
        } catch (Throwable ex) {
            LOG.log(Level.WARNING, "JavaFX AudioBackend unavailable; using silent fallback", ex);
            return new AudioBackend() {
                @Override public void open(Station station, Listener listener, double effectiveVolume, boolean muted, Equalizer equalizer) {
                    if (listener != null) {
                        listener.onReady(java.util.Collections.emptyMap());
                    }
                }
                @Override public void play() {}
                @Override public void pause() {}
                @Override public void stop() {}
                @Override public void setVolume(double effectiveVolume) {}
                @Override public void setMute(boolean muted) {}
                @Override public void applyEqualizer(Equalizer equalizer) {}
                @Override public void dispose() {}
            };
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
        Motion.setReduceMotion(clean.reduceMotion());
        try {
            vault.saveSettings(clean);
        } catch (VaultException ex) {
            LOG.log(Level.WARNING, "Failed saving settings to vault", ex);
        }
        eventBus.publish(new DayPulseEvent.SettingsChanged(clock.instant(), clean));
    }

    public synchronized void updateDemoOverrides(DemoOverrides updated) {
        DemoOverrides clean = updated;
        if (clean == null) {
            clean = DemoOverrides.none();
        }
        this.demoOverrides = clean;
        httpGateway.setSimulatedOffline(clean.simulateOffline());
        eventBus.publish(new DayPulseEvent.DemoOverridesChanged(clock.instant(), clean));
    }

    public ThemeMode resolveActiveThemeMode() {
        Settings current = getSettings();
        DemoOverrides overrides = getDemoOverrides();
        if (current.themePreference() == com.daypulse.model.ThemePreference.AUTO
                && overrides.timeOfDay() != DemoOverrides.TimeOfDayOverride.LIVE) {
            switch (overrides.timeOfDay()) {
                case DAY:
                case GOLDEN_HOUR:
                    return ThemeMode.LIGHT;
                case DAWN:
                case DUSK:
                case NIGHT:
                case LIVE:
                default:
                    return ThemeMode.DARK;
            }
        }
        CityLocation city = current.city();
        LocalTime cityNow = TimeUtil.nowInZone(clock, city.zoneId()).toLocalTime();
        return current.themePreference().resolve(cityNow, latestSunrise, latestSunset);
    }

    public int clearAllCaches() {
        return vault.clearAllCaches();
    }
}
