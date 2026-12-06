package com.daypulse.app;

import com.daypulse.core.CityLocation;
import com.daypulse.core.DayPulseEvent;
import com.daypulse.core.DayPulseModule;
import com.daypulse.core.DemoOverrides;
import com.daypulse.core.Settings;
import com.daypulse.core.StreakState;
import com.daypulse.core.ThemeMode;
import com.daypulse.core.ThemePreference;
import com.daypulse.module.ControlsGalleryOverlay;
import com.daypulse.module.DevDemoPanel;
import com.daypulse.module.DigestOverlay;
import com.daypulse.module.OnboardingOverlay;
import com.daypulse.module.SettingsOverlay;
import com.daypulse.sound.PlayerEngine;
import com.daypulse.sound.PlayerState;
import com.daypulse.sound.Station;
import com.daypulse.ui.AutopilotBenchmark;
import com.daypulse.ui.Chip;
import com.daypulse.ui.FloatingDock;
import com.daypulse.ui.Icons;
import com.daypulse.ui.MiniPlayer;
import com.daypulse.ui.Motion;
import com.daypulse.ui.MotionTokens;
import com.daypulse.ui.PerfHudOverlay;
import com.daypulse.ui.SkyRenderer;
import com.daypulse.ui.Toast;
import com.daypulse.ui.controls.IconButton;
import com.daypulse.ui.controls.SmoothScroll;
import com.daypulse.ui.controls.SvgIcons;
import com.daypulse.util.TimeUtil;
import com.daypulse.weather.SkyState;
import javafx.animation.FadeTransition;
import javafx.animation.ParallelTransition;
import javafx.animation.PauseTransition;
import javafx.application.Platform;
import javafx.geometry.Bounds;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.util.Duration;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TextInputControl;
import javafx.scene.control.Tooltip;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;

import java.time.ZonedDateTime;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

/**
 * Coordinates the DayPulse Daily Rhythm Hub shell: ambient sky backdrop,
 * top header bar, single-workspace viewport with parallax transitions,
 * floating dock, toast notifications, Settings, Onboarding, Dev/Demo panel, and Digest slide-over.
 */
public class ShellController {

    private final AppContext context;
    private final ModuleRegistry registry;
    private final Consumer<String> externalUrlOpener;
    private final Consumer<ThemeMode> themeApplier;

    private final StackPane root = new StackPane();
    private final SkyRenderer skyPane = new SkyRenderer();
    private final BorderPane mainChrome = new BorderPane();
    private final StackPane workspaceViewport = new StackPane();
    private final ScrollPane workspaceScroll = new ScrollPane(workspaceViewport);
    private final Toast toast = new Toast();

    private final FloatingDock dock;
    private final MiniPlayer miniPlayer;
    private final DigestOverlay digestOverlay;
    private final SettingsOverlay settingsOverlay;
    private final DevDemoPanel devDemoPanel;
    private final ControlsGalleryOverlay controlsGallery;
    private final PerfHudOverlay perfHud = new PerfHudOverlay();
    private final OnboardingOverlay onboardingOverlay;
    private AutopilotBenchmark autopilot;

    private Label greetingLabel;
    private Label dateLabel;
    private Chip cityChip;
    private Chip statusChip;
    private Chip streakChip;
    private IconButton themeToggleButton;

    private ThemeMode activeThemeMode;
    private DayPulseModule activeModule;
    private int activeIndex = -1;
    private ParallelTransition activeTransition;
    private FadeTransition themeFadeTransition;
    private PauseTransition webPrewarmPause;
    private int prewarmModuleCursor = 0;
    private boolean windowMinimized = false;
    private boolean networkFallbackActive = false;
    private final java.util.Set<String> firstStaggeredModules = new java.util.HashSet<>();

    public ShellController(
            AppContext context,
            ModuleRegistry registry,
            Consumer<String> externalUrlOpener,
            Consumer<ThemeMode> themeApplier) {
        this.context = context;
        this.registry = registry;
        this.externalUrlOpener = externalUrlOpener;
        this.themeApplier = themeApplier;

        this.dock = new FloatingDock(
                registry.getModules(),
                context.getMotionSettings()::isReduceMotion,
                this::selectModule,
                this::toggleDigest);

        this.miniPlayer = new MiniPlayer(
                context.getPlayerEngine(),
                context.getMotionSettings()::isReduceMotion,
                () -> registry.findById("soundpulse").ifPresent(this::selectModule));

        this.digestOverlay = new DigestOverlay(
                context,
                registry,
                this.externalUrlOpener,
                msg -> toast.show(msg, isReduceMotion()));
        this.digestOverlay.setOnCloseCallback(() -> dock.setDigestOpen(false));

        this.settingsOverlay = new SettingsOverlay(context, msg -> toast.show(msg, isReduceMotion()));
        this.controlsGallery = new ControlsGalleryOverlay(context);
        this.devDemoPanel = new DevDemoPanel(
                context,
                perfHud::toggle,
                () -> startAutopilotBenchmark(false),
                this::openControlsGallery);
        this.onboardingOverlay = new OnboardingOverlay(context, () ->
                toast.show("Welcome to DayPulse", isReduceMotion()));

        buildLayout();
        subscribeToBus();
        attachPlayerMiniSync();
        syncFromSettings(context.getSettings());
        syncFromDemoOverrides(context.getDemoOverrides());
        syncStreakChip(context.getStreakTracker().getStreakState());
    }

    public StackPane getRoot() {
        return root;
    }

    /**
     * Installs shell-wide keyboard shortcuts ({@code Ctrl+1..5}, {@code Ctrl+D},
     * {@code Ctrl+Shift+D}, {@code Esc}).
     */
    public void attachShortcuts(Scene scene) {
        scene.addEventFilter(KeyEvent.KEY_PRESSED, event -> {
            if (event.getCode() == KeyCode.ESCAPE) {
                if (controlsGallery.isVisible()) {
                    controlsGallery.close();
                    event.consume();
                    return;
                }
                if (settingsOverlay.isOpen()) {
                    settingsOverlay.close();
                    event.consume();
                    return;
                }
                if (digestOverlay.isOpen()) {
                    digestOverlay.close();
                    dock.setDigestOpen(false);
                    event.consume();
                    return;
                }
                if (devDemoPanel.isOpen()) {
                    devDemoPanel.close();
                    event.consume();
                    return;
                }
            }
            if (event.isControlDown()) {
                if (event.getCode() == KeyCode.D && event.isShiftDown()) {
                    devDemoPanel.toggle();
                    event.consume();
                    return;
                }
                if (event.getCode() == KeyCode.F && event.isShiftDown()) {
                    perfHud.toggle();
                    event.consume();
                    return;
                }
                if (event.getCode() == KeyCode.G && event.isShiftDown()) {
                    controlsGallery.toggle();
                    event.consume();
                    return;
                }
                switch (event.getCode()) {
                    case DIGIT1 -> { selectByShortcut(0, event); return; }
                    case DIGIT2 -> { selectByShortcut(1, event); return; }
                    case DIGIT3 -> { selectByShortcut(2, event); return; }
                    case DIGIT4 -> { selectByShortcut(3, event); return; }
                    case DIGIT5 -> { selectByShortcut(4, event); return; }
                    case D -> {
                        toggleDigest();
                        event.consume();
                        return;
                    }
                    default -> {
                    }
                }
            }

            if (!(scene.getFocusOwner() instanceof TextInputControl)) {
                PlayerEngine player = context.getPlayerEngine();
                switch (event.getCode()) {
                    case SPACE -> {
                        player.togglePlayPause();
                        event.consume();
                    }
                    case UP -> {
                        player.setVolume(player.getVolume() + 0.05);
                        event.consume();
                    }
                    case DOWN -> {
                        player.setVolume(player.getVolume() - 0.05);
                        event.consume();
                    }
                    case M -> {
                        player.toggleMute();
                        event.consume();
                    }
                    default -> {
                    }
                }
            }
        });
    }

    /**
     * Activates the initial workspace, starts ambient sky animation, and shows first-run onboarding if needed.
     */
    public void start() {
        skyPane.start();
        registry.getByIndex(0).ifPresent(this::selectModule);
        if (!context.getSettings().onboardingCompleted()) {
            onboardingOverlay.show();
        }
        webPrewarmPause = new PauseTransition(Duration.millis(300));
        webPrewarmPause.setOnFinished(e -> stepIdlePrewarm());
        webPrewarmPause.play();
    }

    private void stepIdlePrewarm() {
        List<DayPulseModule> mods = registry.getModules();
        if (prewarmModuleCursor < mods.size()) {
            mods.get(prewarmModuleCursor).getView();
            prewarmModuleCursor++;
            webPrewarmPause = new PauseTransition(Duration.millis(120));
            webPrewarmPause.setOnFinished(e -> stepIdlePrewarm());
            webPrewarmPause.play();
            return;
        }
        digestOverlay.prewarm();
        webPrewarmPause = null;
    }

    private void prewarmAllModulesAndDigest() {
        if (webPrewarmPause != null) {
            webPrewarmPause.stop();
            webPrewarmPause = null;
        }
        for (DayPulseModule mod : registry.getModules()) {
            mod.getView();
        }
        prewarmModuleCursor = registry.getModules().size();
        digestOverlay.prewarm();
    }

    public void setWindowMinimized(boolean minimized) {
        this.windowMinimized = minimized;
        if (minimized) {
            skyPane.stop();
            if (activeModule != null) {
                activeModule.onHide();
            }
        } else {
            skyPane.start();
            if (activeModule != null) {
                activeModule.onShow();
            }
        }
    }

    public void shutdown() {
        if (webPrewarmPause != null) {
            webPrewarmPause.stop();
        }
        if (autopilot != null) {
            autopilot.cancel();
        }
        perfHud.close();
        skyPane.stop();
        if (activeModule != null) {
            activeModule.onHide();
        }
        context.getPlayerEngine().shutdown();
    }

    private void openControlsGallery() {
        devDemoPanel.close();
        controlsGallery.open();
    }

    private void buildLayout() {
        mainChrome.setMinSize(0, 0);
        mainChrome.setPadding(new Insets(14, 24, 18, 24));

        workspaceViewport.setMinSize(0, 0);
        workspaceViewport.setAlignment(Pos.TOP_CENTER);
        workspaceViewport.minHeightProperty().bind(workspaceScroll.viewportBoundsProperty().map(Bounds::getHeight));
        workspaceScroll.setMinSize(0, 0);
        workspaceScroll.setPrefSize(0, 0);
        workspaceScroll.setFitToWidth(true);
        workspaceScroll.setFitToHeight(false);
        workspaceScroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        workspaceScroll.setVbarPolicy(ScrollPane.ScrollBarPolicy.AS_NEEDED);
        workspaceScroll.getStyleClass().add("workspace-scroll");
        SmoothScroll.attach(workspaceScroll);

        mainChrome.setTop(buildTopBar());
        mainChrome.setCenter(workspaceScroll);
        mainChrome.setBottom(buildBottomDockBar());

        BorderPane.setMargin(workspaceScroll, new Insets(8, 0, 8, 0));

        StackPane.setAlignment(devDemoPanel, Pos.BOTTOM_LEFT);
        StackPane.setMargin(devDemoPanel, new Insets(0, 0, 96, 28));

        StackPane.setAlignment(perfHud, Pos.TOP_RIGHT);
        StackPane.setMargin(perfHud, new Insets(74, 24, 0, 0));

        StackPane.setAlignment(toast, Pos.TOP_CENTER);
        StackPane.setMargin(toast, new Insets(18, 0, 0, 0));

        root.getChildren().addAll(
                skyPane,
                mainChrome,
                devDemoPanel,
                controlsGallery,
                perfHud,
                digestOverlay,
                settingsOverlay,
                onboardingOverlay,
                toast);
    }

    private HBox buildTopBar() {
        VBox greetingBox = new VBox(2);
        greetingLabel = new Label();
        greetingLabel.getStyleClass().addAll("font-serif", "type-28");
        dateLabel = new Label();
        dateLabel.getStyleClass().addAll("type-12", "text-muted");
        greetingBox.getChildren().addAll(greetingLabel, dateLabel);

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        cityChip = new Chip("Dhaka", "chip-blue", null);
        statusChip = new Chip("Online", "chip-mint", Color.web("#6EE7B7"));
        streakChip = new Chip("0d streak", "chip-amber", null);
        cityChip.setMinWidth(Region.USE_PREF_SIZE);
        statusChip.setMinWidth(Region.USE_PREF_SIZE);
        streakChip.setMinWidth(Region.USE_PREF_SIZE);

        IconButton devToggleButton = new IconButton(
                SvgIcons.Icon.SLIDERS,
                "Toggle Dev Demo panel",
                "Dev / Demo Panel (Ctrl+Shift+D)");
        devToggleButton.setMinWidth(Region.USE_PREF_SIZE);
        devToggleButton.setOnAction(e -> devDemoPanel.toggle());

        themeToggleButton = new IconButton(
                SvgIcons.Icon.MOON,
                "Switch theme",
                "Switch Dark / Light theme");
        themeToggleButton.setMinWidth(Region.USE_PREF_SIZE);
        themeToggleButton.setOnAction(e -> quickToggleTheme());

        IconButton settingsButton = new IconButton(
                SvgIcons.Icon.SETTINGS,
                "Open Settings",
                "Settings");
        settingsButton.setMinWidth(Region.USE_PREF_SIZE);
        settingsButton.setOnAction(e -> settingsOverlay.open());

        HBox chips = new HBox(10, cityChip, statusChip, streakChip, devToggleButton, themeToggleButton, settingsButton);
        chips.setAlignment(Pos.CENTER_RIGHT);
        chips.setFillHeight(false);
        chips.setMinWidth(Region.USE_PREF_SIZE);

        HBox header = new HBox(16, greetingBox, spacer, chips);
        header.setAlignment(Pos.CENTER_LEFT);
        return header;
    }

    private VBox buildBottomDockBar() {
        VBox dockHolder = new VBox(8, miniPlayer, dock);
        dockHolder.setAlignment(Pos.BOTTOM_CENTER);
        return dockHolder;
    }

    private void attachPlayerMiniSync() {
        context.getPlayerEngine().addObserver(new PlayerEngine.Observer() {
            @Override
            public void onStateChanged(PlayerState state, Station currentStation) {
                Platform.runLater(() -> updateMiniPlayer());
            }

            @Override
            public void onStatusMessage(String message) {
                if (message != null && !message.isBlank()) {
                    Platform.runLater(() -> toast.show(message, isReduceMotion()));
                }
            }

            @Override
            public void onReconnectExhausted(Station failedStation, String reason) {
                Platform.runLater(() -> toast.show(
                        "Stream unavailable after 5 retries — open SoundPulse to try a similar station",
                        isReduceMotion()));
            }
        });
        updateMiniPlayer();
    }

    private String lastMiniArtStationKey = "";

    private void updateMiniPlayer() {
        PlayerEngine engine = context.getPlayerEngine();
        boolean onSoundPulse = activeModule != null && "soundpulse".equals(activeModule.getId());
        Station station = engine.getCurrentStation().orElse(null);
        miniPlayer.update(
                engine.getState(),
                station,
                engine.getVolume(),
                onSoundPulse,
                isReduceMotion());
        if (station != null && !station.canonicalStreamKey().equals(lastMiniArtStationKey)) {
            lastMiniArtStationKey = station.canonicalStreamKey();
            if (!station.favicon().isBlank()) {
                Thread artLoader = new Thread(() -> context.getArtworkCache()
                        .loadThumbnail(station.favicon(), 72)
                        .ifPresent(img -> Platform.runLater(() -> miniPlayer.setArtwork(station, img))),
                        "daypulse-mini-logo");
                artLoader.setDaemon(true);
                artLoader.start();
            }
        }
    }

    private void subscribeToBus() {
        context.getEventBus().subscribe(DayPulseEvent.SettingsChanged.class,
                event -> Platform.runLater(() -> syncFromSettings(event.settings())));
        context.getEventBus().subscribe(DayPulseEvent.DemoOverridesChanged.class,
                event -> Platform.runLater(() -> syncFromDemoOverrides(event.overrides())));
        context.getEventBus().subscribe(DayPulseEvent.WeatherUpdated.class,
                event -> Platform.runLater(() -> {
                    networkFallbackActive = event.fromCache();
                    updateNetworkStatusChip();
                    refreshSkyAndTheme();
                }));
        context.getEventBus().subscribe(DayPulseEvent.StreakUpdated.class,
                event -> Platform.runLater(() -> syncStreakChip(event.streakState())));
        context.getEventBus().subscribe(DayPulseEvent.MoodSoundtrackRequested.class, event -> {
            if (event.switchWorkspace()) {
                Platform.runLater(() -> registry.findById("soundpulse").ifPresent(this::selectModule));
            }
        });
        context.getEventBus().subscribe(DayPulseEvent.OpenSettingsRequested.class,
                event -> Platform.runLater(settingsOverlay::open));
        context.getEventBus().subscribe(DayPulseEvent.OpenExternalUrlRequested.class,
                event -> Platform.runLater(() -> openExternalSafe(event.url())));
    }

    private void openExternalSafe(String rawUrl) {
        if (rawUrl == null || rawUrl.isBlank()) {
            return;
        }
        String lower = rawUrl.trim().toLowerCase(Locale.ROOT);
        if (lower.startsWith("https://") || lower.startsWith("http://")) {
            externalUrlOpener.accept(rawUrl.trim());
        }
    }

    private void syncFromSettings(Settings settings) {
        CityLocation city = settings.city();
        ZonedDateTime cityNow = TimeUtil.nowInZone(context.getClock(), city.zoneId());
        greetingLabel.setText(TimeUtil.greetingFor(cityNow.toLocalTime(), settings.userName()));
        dateLabel.setText(TimeUtil.formatHeaderDate(cityNow) + "  •  " + city.name());

        cityChip.setText(city.name());
        digestOverlay.setCityName(city.name());
        skyPane.setReduceMotion(settings.reduceMotion());
        if (windowMinimized) {
            skyPane.stop();
        }
        applyTextScale(settings.textScalePercent());
        refreshSkyAndTheme();
    }

    private void syncFromDemoOverrides(DemoOverrides overrides) {
        updateNetworkStatusChip();
        refreshSkyAndTheme();
    }

    private void updateNetworkStatusChip() {
        boolean simOffline = context.getDemoOverrides().simulateOffline();
        boolean offline = simOffline || networkFallbackActive;
        statusChip.getStyleClass().removeAll("chip-mint", "chip-coral");
        statusChip.getStyleClass().add(offline ? "chip-coral" : "chip-mint");
        statusChip.setText(simOffline ? "Offline (sim)" : (networkFallbackActive ? "Offline (cached)" : "Online"));
        statusChip.setDotColor(Color.web(offline ? "#FF7A7A" : "#6EE7B7"));
    }

    private void refreshSkyAndTheme() {
        CityLocation city = context.getSettings().city();
        ZonedDateTime cityNow = TimeUtil.nowInZone(context.getClock(), city.zoneId());
        SkyState sky = SkyState.compute(
                context.getLatestWeatherSnapshot(),
                cityNow.toLocalTime(),
                context.getDemoOverrides());
        skyPane.setSkyState(sky);
        refreshTheme();
    }

    private void syncStreakChip(StreakState state) {
        streakChip.setText(state.currentStreak() + "d streak");
    }

    private void applyTextScale(int textScalePercent) {
        double px = 14.0 * (textScalePercent / 100.0);
        root.setStyle(String.format(Locale.ROOT, "-fx-font-size: %.2fpx;", px));
    }

    private void refreshTheme() {
        ThemeMode nextMode = context.resolveActiveThemeMode();
        if (nextMode != activeThemeMode) {
            boolean shouldCrossfade = activeThemeMode != null
                    && !isReduceMotion()
                    && !windowMinimized
                    && root.getWidth() > 0
                    && root.getHeight() > 0;
            activeThemeMode = nextMode;
            if (shouldCrossfade) {
                crossfadeTheme(nextMode);
            } else {
                applyThemeImmediate(nextMode);
            }
        }
    }

    private void applyThemeImmediate(ThemeMode nextMode) {
        themeApplier.accept(nextMode);
        skyPane.setThemeMode(nextMode);
        digestOverlay.setThemeMode(nextMode);
        themeToggleButton.setIcon(nextMode == ThemeMode.DARK ? SvgIcons.Icon.MOON : SvgIcons.Icon.SUN, 16);
    }

    /**
     * Smooth 1.5 s visual crossfade during automatic/manual theme changes unless Reduce Motion is active.
     */
    private void crossfadeTheme(ThemeMode nextMode) {
        if (themeFadeTransition != null) {
            themeFadeTransition.stop();
            themeFadeTransition = null;
        }
        try {
            Region veil = new Region();
            veil.setMouseTransparent(true);
            String outgoingBg = nextMode == ThemeMode.LIGHT ? "#0B1020" : "#F7F4EE";
            veil.setStyle("-fx-background-color: " + outgoingBg + ";");
            veil.setOpacity(0.72);
            Motion.enableSpeedCache(veil);
            root.getChildren().add(veil);
            applyThemeImmediate(nextMode);

            FadeTransition fade = new FadeTransition(Motion.BASE, veil);
            fade.setFromValue(0.72);
            fade.setToValue(0.0);
            fade.setInterpolator(Motion.DECELERATE);
            fade.setOnFinished(e -> {
                Motion.clearSpeedCache(veil);
                root.getChildren().remove(veil);
                themeFadeTransition = null;
            });
            themeFadeTransition = fade;
            fade.play();
        } catch (Exception ex) {
            applyThemeImmediate(nextMode);
        }
    }

    private void quickToggleTheme() {
        ThemeMode next = activeThemeMode == ThemeMode.DARK ? ThemeMode.LIGHT : ThemeMode.DARK;
        ThemePreference nextPref = next == ThemeMode.DARK ? ThemePreference.DARK : ThemePreference.LIGHT;
        context.updateSettings(context.getSettings().withThemePreference(nextPref));
        toast.show("Theme: " + next.getDisplayName(), isReduceMotion());
    }

    private void selectByShortcut(int index, KeyEvent event) {
        registry.getByIndex(index).ifPresent(this::selectModule);
        event.consume();
    }

    public void selectModule(DayPulseModule nextModule) {
        if (nextModule == null || nextModule == activeModule) {
            return;
        }
        if (activeTransition != null) {
            activeTransition.stop();
            activeTransition = null;
        }

        DayPulseModule previous = activeModule;
        int previousIndex = activeIndex;
        int nextIndex = registry.indexOf(nextModule);
        boolean forward = previousIndex < 0 || nextIndex >= previousIndex;

        Node incomingView = nextModule.getView();
        Node outgoingView = previous != null ? previous.getView() : null;

        if (previous != null) {
            previous.onHide();
        }
        if (!workspaceViewport.getChildren().contains(incomingView)) {
            workspaceViewport.getChildren().add(incomingView);
        }

        activeModule = nextModule;
        activeIndex = nextIndex;
        dock.setActiveModuleIndex(nextIndex);
        skyPane.setCalmMode(nextIndex != 0);
        updateMiniPlayer();
        workspaceScroll.setVvalue(0);

        if (outgoingView == null) {
            workspaceViewport.getChildren().setAll(incomingView);
            incomingView.setOpacity(1.0);
            incomingView.setTranslateX(0.0);
            incomingView.setScaleX(1.0);
            incomingView.setScaleY(1.0);
            nextModule.onShow();
            staggerMainCardsOnFirstReveal(nextModule, incomingView);
            return;
        }

        workspaceViewport.getChildren().setAll(outgoingView, incomingView);
        activeTransition = MotionTokens.transitionWorkspace(
                outgoingView,
                incomingView,
                forward,
                isReduceMotion(),
                () -> {
                    workspaceViewport.getChildren().setAll(incomingView);
                    activeTransition = null;
                    nextModule.onShow();
                    staggerMainCardsOnFirstReveal(nextModule, incomingView);
                });
    }

    private void staggerMainCardsOnFirstReveal(DayPulseModule module, Node incomingView) {
        if (module == null || incomingView == null || isReduceMotion()) {
            return;
        }
        if (!firstStaggeredModules.add(module.getId())) {
            return;
        }
        java.util.List<Node> cards = new java.util.ArrayList<>();
        collectTopLevelCards(incomingView, 0, cards);
        if (cards.size() > 1) {
            Motion.stagger(cards, 0.0, 10.0, Motion.FAST);
        }
    }

    private static void collectTopLevelCards(Node node, int depth, java.util.List<Node> out) {
        if (node == null || !node.isVisible() || out.size() >= Motion.MAX_STAGGER_ITEMS) {
            return;
        }
        if (node.getStyleClass().contains("glass-card")) {
            out.add(node);
            return;
        }
        if (depth < 3 && node instanceof javafx.scene.Parent parent) {
            for (Node child : parent.getChildrenUnmodifiable()) {
                collectTopLevelCards(child, depth + 1, out);
            }
        }
    }

    private void toggleDigest() {
        digestOverlay.toggle();
        dock.setDigestOpen(digestOverlay.isOpen());
    }

    /**
     * Launches the dev 60-second autopilot benchmark driving all workspaces, sliders,
     * Digest drawer, themes, and SoundPulse tuning to write {@code docs/PERFORMANCE.md}.
     */
    public void startAutopilotBenchmark(boolean exitOnFinish) {
        if (autopilot != null && autopilot.isRunning()) {
            toast.show("Autopilot benchmark already running", isReduceMotion());
            return;
        }
        devDemoPanel.close();
        prewarmAllModulesAndDigest();
        PauseTransition settlePause = new PauseTransition(Duration.millis(650));
        settlePause.setOnFinished(ev -> {
            autopilot = new AutopilotBenchmark(context, registry, new AutopilotBenchmark.HostCallbacks() {
                @Override
                public void selectModule(DayPulseModule module) {
                    ShellController.this.selectModule(module);
                }

                @Override
                public void openDigest() {
                    digestOverlay.open();
                    dock.setDigestOpen(true);
                }

                @Override
                public void closeDigest() {
                    digestOverlay.close();
                    dock.setDigestOpen(false);
                }

                @Override
                public void sweepDockButton(int index) {
                    dock.sweepHoverForBenchmark(index);
                }

                @Override
                public Node getWorkspaceRoot() {
                    return workspaceViewport;
                }

                @Override
                public void ensurePerfHudOpen() {
                    perfHud.open();
                }

                @Override
                public void notifyStatus(String message) {
                    toast.show(message, isReduceMotion());
                }
            });
            autopilot.start(summary -> {
                if (exitOnFinish) {
                    shutdown();
                    Platform.exit();
                }
            });
        });
        settlePause.play();
    }

    private boolean isReduceMotion() {
        return context.getMotionSettings().isReduceMotion() || Motion.isReduceMotion();
    }
}
