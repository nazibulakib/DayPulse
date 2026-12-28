package com.daypulse.ui;

import com.daypulse.model.CityLocation;
import com.daypulse.interfaces.DayPulseEvent;
import com.daypulse.abstracts.DayPulseModule;
import com.daypulse.model.DemoOverrides;
import com.daypulse.model.Settings;
import com.daypulse.model.StreakState;
import com.daypulse.model.ThemeMode;
import com.daypulse.logic.PlayerEngine;
import com.daypulse.model.PlayerState;
import com.daypulse.model.Station;
import com.daypulse.fetcher.GeminiAssistantFetcher;
import com.daypulse.logic.TimeUtil;
import com.daypulse.model.SkyState;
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
import javafx.scene.input.ScrollEvent;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.image.Image;
import javafx.scene.paint.Color;

import java.time.ZonedDateTime;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import com.daypulse.logic.AiContextBuilder;
import com.daypulse.logic.AppContext;
import com.daypulse.logic.ModuleRegistry;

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
    private final WallpaperBackgroundPane wallpaperPane = new WallpaperBackgroundPane();
    private final BorderPane mainChrome = new BorderPane();
    private final StackPane workspaceViewport = new StackPane();
    private final ScrollPane workspaceScroll = new ScrollPane(workspaceViewport);
    private final Toast toast = new Toast();

    private final FloatingDock dock;
    private final MiniPlayer miniPlayer;
    private final DigestOverlay digestOverlay;
    private final AiAssistantDrawer aiDrawer;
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
    private IconButton aiToggleButton;
    private IconButton digestToggleButton;
    private IconButton settingsButton;

    private ThemeMode activeThemeMode;
    private DayPulseModule activeModule;
    private int activeIndex = -1;
    private ParallelTransition activeTransition;
    private FadeTransition themeFadeTransition;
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
                this::toggleDigest,
                this::toggleAiDrawer);

        this.miniPlayer = new MiniPlayer(
                context.getPlayerEngine(),
                context.getMotionSettings()::isReduceMotion,
                () -> {
                    DayPulseModule sound = registry.findById("soundpulse");
                    if (sound != null) {
                        selectModule(sound);
                    }
                });

        this.digestOverlay = new DigestOverlay(
                context,
                registry,
                this.externalUrlOpener,
                msg -> toast.show(msg, isReduceMotion()));
        this.digestOverlay.setOnCloseCallback(() -> {
            dock.setDigestOpen(false);
            if (digestToggleButton != null) {
                digestToggleButton.setActiveToggled(false);
            }
        });

        this.aiDrawer = new AiAssistantDrawer(
                context,
                registry,
                this::snapshotShellState,
                new GeminiAssistantFetcher(),
                this.externalUrlOpener,
                msg -> toast.show(msg, isReduceMotion()));
        this.aiDrawer.setOnCloseCallback(() -> {
            dock.setAiOpen(false);
            if (aiToggleButton != null) {
                aiToggleButton.setActiveToggled(false);
            }
        });

        this.settingsOverlay = new SettingsOverlay(context, msg -> toast.show(msg, isReduceMotion()));
        this.settingsOverlay.setOnCloseCallback(() -> {
            if (settingsButton != null) {
                settingsButton.setActiveToggled(false);
            }
        });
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
        scene.addEventFilter(ScrollEvent.SCROLL, event -> {
            if (activeModule == null || !"veriread".equals(activeModule.getId())
                    || !(event.getTarget() instanceof Node target)
                    || !isWithinWorkspace(target)) {
                return;
            }
            if (!isInsideNestedScroller(target)) {
                event.consume();
            }
        });
        scene.addEventFilter(KeyEvent.KEY_PRESSED, event -> {
            if (event.getCode() == KeyCode.ESCAPE) {
                if (controlsGallery.isVisible()) {
                    controlsGallery.close();
                    event.consume();
                    return;
                }
                if (settingsOverlay.isOpen()) {
                    settingsOverlay.close();
                    if (settingsButton != null) {
                        settingsButton.setActiveToggled(false);
                    }
                    event.consume();
                    return;
                }
                if (digestOverlay.isOpen()) {
                    digestOverlay.close();
                    dock.setDigestOpen(false);
                    if (digestToggleButton != null) {
                        digestToggleButton.setActiveToggled(false);
                    }
                    event.consume();
                    return;
                }
                if (aiDrawer.isOpen()) {
                    aiDrawer.close();
                    dock.setAiOpen(false);
                    if (aiToggleButton != null) {
                        aiToggleButton.setActiveToggled(false);
                    }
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
                    case DIGIT1:
                        selectByShortcut(0, event);
                        return;
                    case DIGIT2:
                        selectByShortcut(1, event);
                        return;
                    case DIGIT3:
                        selectByShortcut(2, event);
                        return;
                    case DIGIT4:
                        selectByShortcut(3, event);
                        return;
                    case DIGIT5:
                        selectByShortcut(4, event);
                        return;
                    case D:
                        toggleDigest();
                        event.consume();
                        return;
                    case J:
                        toggleAiDrawer();
                        event.consume();
                        return;
                    default:
                        break;
                }
            }

            if (!(scene.getFocusOwner() instanceof TextInputControl)) {
                PlayerEngine player = context.getPlayerEngine();
                switch (event.getCode()) {
                    case SPACE:
                        player.togglePlayPause();
                        event.consume();
                        break;
                    case UP:
                        player.setVolume(player.getVolume() + 0.05);
                        event.consume();
                        break;
                    case DOWN:
                        player.setVolume(player.getVolume() - 0.05);
                        event.consume();
                        break;
                    case M:
                        player.toggleMute();
                        event.consume();
                        break;
                    default:
                        break;
                }
            }
        });
    }

    private boolean isWithinWorkspace(Node node) {
        Node current = node;
        while (current != null) {
            if (current == workspaceScroll) {
                return true;
            }
            current = current.getParent();
        }
        return false;
    }

    private boolean isInsideNestedScroller(Node node) {
        Node current = node;
        while (current != null && current != workspaceScroll) {
            if (current instanceof ScrollPane || current instanceof javafx.scene.control.ListView<?>) {
                return true;
            }
            current = current.getParent();
        }
        return false;
    }

    /**
     * Activates the initial workspace, starts ambient sky animation, and shows first-run onboarding if needed.
     */
    public void start() {
        DayPulseModule first = registry.getByIndex(0);
        if (first != null) {
            selectModule(first);
        }
        syncBackgroundState();
        if (!context.getSettings().onboardingCompleted()) {
            onboardingOverlay.show();
        }
        // Build secondary workspaces and WebViews only when the user opens them.
        // Eagerly prewarming every module competes with the initial weather fetch
        // and makes the app feel sluggish immediately after launch.
    }

    private void prewarmAllModulesAndDigest() {
        for (DayPulseModule mod : registry.getModules()) {
            mod.getView();
        }
        digestOverlay.prewarm();
        aiDrawer.prewarm();
    }

    public void setWindowMinimized(boolean minimized) {
        this.windowMinimized = minimized;
        syncBackgroundState();
        if (minimized) {
            if (activeModule != null) {
                activeModule.onHide();
            }
        } else {
            if (activeModule != null) {
                activeModule.onShow();
            }
        }
    }

    public void shutdown() {
        if (autopilot != null) {
            autopilot.cancel();
        }
        perfHud.close();
        skyPane.stop();
        wallpaperPane.setActive(false);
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
        mainChrome.setPadding(new Insets(14, 24, 0, 24));

        workspaceViewport.setMinSize(0, 0);
        workspaceViewport.setAlignment(Pos.TOP_CENTER);
        workspaceViewport.setPadding(new Insets(0, 0, 14, 0));
        workspaceViewport.minHeightProperty().bind(workspaceScroll.viewportBoundsProperty().map(Bounds::getHeight));
        workspaceScroll.setMinSize(0, 0);
        workspaceScroll.setPrefSize(0, 0);
        workspaceScroll.setFitToWidth(true);
        workspaceScroll.setFitToHeight(false);
        workspaceScroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        workspaceScroll.setVbarPolicy(ScrollPane.ScrollBarPolicy.AS_NEEDED);
        workspaceScroll.getStyleClass().add("workspace-scroll");
        SmoothScroll.attach(workspaceScroll);

        HBox bottomBar = buildBottomDockBar();
        bottomBar.setPickOnBounds(false);
        bottomBar.setMaxHeight(Region.USE_PREF_SIZE);

        mainChrome.setTop(buildTopBar());
        mainChrome.setCenter(workspaceScroll);
        mainChrome.setBottom(bottomBar);

        BorderPane.setMargin(workspaceScroll, new Insets(8, 0, 0, 0));
        BorderPane.setMargin(bottomBar, new Insets(8, 0, 14, 0));

        StackPane.setAlignment(devDemoPanel, Pos.BOTTOM_LEFT);
        StackPane.setMargin(devDemoPanel, new Insets(0, 0, 84, 28));

        StackPane.setAlignment(perfHud, Pos.TOP_RIGHT);
        StackPane.setMargin(perfHud, new Insets(74, 24, 0, 0));

        StackPane.setAlignment(toast, Pos.TOP_CENTER);
        StackPane.setMargin(toast, new Insets(18, 0, 0, 0));

        root.getChildren().addAll(
                wallpaperPane,
                skyPane,
                mainChrome,
                devDemoPanel,
                controlsGallery,
                perfHud,
                digestOverlay,
                aiDrawer,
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

        Region separator = new Region();
        separator.getStyleClass().add("dock-separator");

        aiToggleButton = new IconButton(
                SvgIcons.Icon.SPARKLES,
                "Toggle DayPulse AI",
                "DayPulse AI Assistant (Ctrl+J)");
        aiToggleButton.setMinWidth(Region.USE_PREF_SIZE);
        aiToggleButton.setOnAction(e -> toggleAiDrawer());

        digestToggleButton = new IconButton(
                SvgIcons.Icon.FILE_TEXT,
                "Toggle Daily Digest",
                "Daily Digest (Ctrl+D)");
        digestToggleButton.setMinWidth(Region.USE_PREF_SIZE);
        digestToggleButton.setOnAction(e -> toggleDigest());

        settingsButton = new IconButton(
                SvgIcons.Icon.SETTINGS,
                "Open Settings",
                "Settings");
        settingsButton.setMinWidth(Region.USE_PREF_SIZE);
        settingsButton.setOnAction(e -> toggleSettings());

        HBox utilityPill = new HBox(8, cityChip, statusChip, streakChip, separator,
                aiToggleButton, digestToggleButton, settingsButton);
        utilityPill.setAlignment(Pos.CENTER);
        utilityPill.setFillHeight(false);
        utilityPill.getStyleClass().addAll("dock-pill", "top-utility-pill");
        utilityPill.setMinWidth(Region.USE_PREF_SIZE);
        utilityPill.setMaxHeight(Region.USE_PREF_SIZE);

        HBox header = new HBox(16, greetingBox, spacer, utilityPill);
        header.setAlignment(Pos.CENTER_LEFT);
        return header;
    }

    private HBox buildBottomDockBar() {
        HBox dockHolder = new HBox(12, dock, miniPlayer);
        dockHolder.setAlignment(Pos.CENTER);
        dockHolder.setFillHeight(false);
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
        Station station = engine.getCurrentStation();
        miniPlayer.update(
                engine.getState(),
                station,
                engine.getVolume(),
                onSoundPulse,
                isReduceMotion());
        boolean miniVisible = station != null && !onSoundPulse && engine.getState() != PlayerState.IDLE;
        updateWorkspaceBottomPadding(onSoundPulse, miniVisible);
        if (station != null && !station.canonicalStreamKey().equals(lastMiniArtStationKey)) {
            lastMiniArtStationKey = station.canonicalStreamKey();
            if (!station.favicon().isBlank()) {
                Thread artLoader = new Thread(() -> {
                    Image img = context.getArtworkCache().loadThumbnail(station.favicon(), 72);
                    if (img != null) {
                        Platform.runLater(() -> miniPlayer.setArtwork(station, img));
                    }
                }, "daypulse-mini-logo");
                artLoader.setDaemon(true);
                artLoader.start();
            }
        }
    }

    private void updateWorkspaceBottomPadding(boolean onSoundPulse, boolean miniVisible) {
        workspaceViewport.setPadding(new Insets(0, 0, 14, 0));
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
                Platform.runLater(() -> {
                    DayPulseModule sound = registry.findById("soundpulse");
                    if (sound != null) {
                        selectModule(sound);
                    }
                });
            }
        });
        context.getEventBus().subscribe(DayPulseEvent.OpenSettingsRequested.class,
                event -> Platform.runLater(this::openSettings));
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
        wallpaperPane.setReduceMotion(settings.reduceMotion());
        syncBackgroundState();
        applyTextScale(settings.textScalePercent());
        refreshSkyAndTheme();
    }

    private void syncFromDemoOverrides(DemoOverrides overrides) {
        updateNetworkStatusChip();
        aiDrawer.refreshConnectionStatus();
        refreshSkyAndTheme();
    }

    private void updateNetworkStatusChip() {
        boolean simOffline = context.getDemoOverrides().simulateOffline();
        boolean offline = simOffline || networkFallbackActive;
        statusChip.getStyleClass().removeAll("chip-mint", "chip-coral");
        statusChip.getStyleClass().add(offline ? "chip-coral" : "chip-mint");
        if (simOffline) {
            statusChip.setText("Offline (sim)");
        } else if (networkFallbackActive) {
            statusChip.setText("Offline (cached)");
        } else {
            statusChip.setText("Online");
        }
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
        wallpaperPane.setThemeMode(nextMode);
        digestOverlay.setThemeMode(nextMode);
        aiDrawer.setThemeMode(nextMode);
        miniPlayer.setThemeMode(nextMode);
    }

    private void syncBackgroundState() {
        boolean weatherTabActive = activeModule == null || "morning-pulse".equals(activeModule.getId());
        if (windowMinimized) {
            skyPane.stop();
            wallpaperPane.setActive(false);
            return;
        }
        if (weatherTabActive) {
            wallpaperPane.setActive(false);
            wallpaperPane.setVisible(false);
            skyPane.setCalmMode(false);
            skyPane.setVisible(true);
            skyPane.start();
        } else {
            skyPane.stop();
            skyPane.setVisible(false);
            wallpaperPane.setThemeMode(activeThemeMode);
            wallpaperPane.setVisible(true);
            wallpaperPane.setActive(true);
        }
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

    private void selectByShortcut(int index, KeyEvent event) {
        DayPulseModule target = registry.getByIndex(index);
        if (target != null) {
            selectModule(target);
        }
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
        boolean veriReadActive = "veriread".equals(nextModule.getId());
        workspaceScroll.setFitToHeight(veriReadActive);
        workspaceScroll.setVbarPolicy(veriReadActive
                ? ScrollPane.ScrollBarPolicy.NEVER
                : ScrollPane.ScrollBarPolicy.AS_NEEDED);
        SmoothScroll.blockOuterScroll(workspaceScroll, veriReadActive);
        dock.setActiveModuleIndex(nextIndex);
        syncBackgroundState();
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
        if (!digestOverlay.isOpen() && aiDrawer.isOpen()) {
            aiDrawer.close();
            dock.setAiOpen(false);
            if (aiToggleButton != null) {
                aiToggleButton.setActiveToggled(false);
            }
        }
        digestOverlay.toggle();
        boolean opened = digestOverlay.isOpen();
        dock.setDigestOpen(opened);
        if (digestToggleButton != null) {
            digestToggleButton.setActiveToggled(opened);
        }
    }

    private void toggleAiDrawer() {
        if (!aiDrawer.isOpen() && digestOverlay.isOpen()) {
            digestOverlay.close();
            dock.setDigestOpen(false);
            if (digestToggleButton != null) {
                digestToggleButton.setActiveToggled(false);
            }
        }
        aiDrawer.toggle();
        boolean opened = aiDrawer.isOpen();
        dock.setAiOpen(opened);
        if (aiToggleButton != null) {
            aiToggleButton.setActiveToggled(opened);
        }
    }

    private void toggleSettings() {
        if (settingsOverlay.isOpen()) {
            settingsOverlay.close();
            if (settingsButton != null) {
                settingsButton.setActiveToggled(false);
            }
        } else {
            openSettings();
        }
    }

    private void openSettings() {
        settingsOverlay.open();
        if (settingsButton != null) {
            settingsButton.setActiveToggled(settingsOverlay.isOpen());
        }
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

    public DayPulseModule getActiveModule() {
        return activeModule;
    }

    private AiContextBuilder.ShellState snapshotShellState() {
        String modId = activeModule != null ? activeModule.getId() : "";
        String modTitle = activeModule != null ? activeModule.getTitle() : "";
        String overlay = "";
        if (digestOverlay != null && digestOverlay.isOpen()) {
            overlay = "Daily Digest";
        } else if (settingsOverlay != null && settingsOverlay.isOpen()) {
            overlay = "Settings";
        } else if (aiDrawer != null && aiDrawer.isOpen()) {
            overlay = "DayPulse AI Drawer";
        }
        return new AiContextBuilder.ShellState(modId, modTitle, overlay, activeThemeMode);
    }

    private boolean isReduceMotion() {
        return context.getMotionSettings().isReduceMotion() || Motion.isReduceMotion();
    }
}
