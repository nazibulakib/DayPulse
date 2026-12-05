package com.daypulse.app;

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
import com.daypulse.util.AppLogging;
import com.daypulse.util.TimeUtil;
import com.daypulse.util.VaultException;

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

    private Settings settings;
    private DemoOverrides demoOverrides = DemoOverrides.none();
    private LocalTime latestSunrise;
    private LocalTime latestSunset;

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
