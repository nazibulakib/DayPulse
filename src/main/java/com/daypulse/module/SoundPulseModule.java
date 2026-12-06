package com.daypulse.module;

import com.daypulse.app.AppContext;
import com.daypulse.core.DailyRecord;
import com.daypulse.core.DayPulseEvent;
import com.daypulse.core.DayPulseModule;
import com.daypulse.core.DigestSection;
import com.daypulse.core.Settings;
import com.daypulse.core.ThemeMode;
import com.daypulse.sound.ArtColorExtractor;
import com.daypulse.sound.EqPreset;
import com.daypulse.sound.Equalizer;
import com.daypulse.sound.M3uCodec;
import com.daypulse.sound.MoodProfile;
import com.daypulse.sound.PlayerEngine;
import com.daypulse.sound.PlayerState;
import com.daypulse.sound.Station;
import com.daypulse.sound.StationFilter;
import com.daypulse.sound.StationQuery;
import com.daypulse.sound.StationSort;
import com.daypulse.ui.BarsVisualizer;
import com.daypulse.ui.Card;
import com.daypulse.ui.Chip;
import com.daypulse.ui.CircularVisualizer;
import com.daypulse.ui.FrameClock;
import com.daypulse.ui.Motion;
import com.daypulse.ui.MotionTokens;
import com.daypulse.ui.TuningDialCanvas;
import com.daypulse.ui.Visualizer;
import com.daypulse.ui.WaveVisualizer;
import com.daypulse.ui.controls.AnimatedTabs;
import com.daypulse.ui.controls.IconButton;
import com.daypulse.ui.controls.ModernComboBox;
import com.daypulse.ui.controls.ModernSlider;
import com.daypulse.ui.controls.ModernTooltip;
import com.daypulse.ui.controls.ProgressRing;
import com.daypulse.ui.controls.SegmentedControl;
import com.daypulse.ui.controls.SmoothScroll;
import com.daypulse.ui.controls.StateBanner;
import com.daypulse.ui.controls.SvgIcons;
import com.daypulse.ui.controls.ToggleSwitch;
import com.daypulse.util.TimeUtil;
import com.daypulse.util.VaultException;
import com.daypulse.weather.SkyState;
import com.daypulse.weather.WeatherCondition;
import com.daypulse.weather.WeatherSnapshot;
import com.daypulse.web.HtmlEscape;
import javafx.animation.Animation;
import javafx.animation.FadeTransition;
import javafx.application.Platform;
import javafx.collections.FXCollections;
import javafx.concurrent.Task;
import javafx.geometry.Insets;
import javafx.geometry.Orientation;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.canvas.Canvas;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.TextField;
import javafx.scene.control.TextInputControl;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Pane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.shape.Circle;
import javafx.scene.shape.Rectangle;
import javafx.stage.FileChooser;
import javafx.util.Duration;

import java.io.File;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * SoundPulse workspace: live internet radio tuner backed by Radio Browser and the bundled
 * curated fallback catalog, featuring 6 quick-tune presets (keys 1-6), frequency dial strip,
 * pulsing LIVE indicator, 3 switchable audio visualizers, 10-band AudioEqualizer, sleep timer,
 * exponential reconnect backoff, last-20 listening history, and M3U favorites import/export.
 */
public class SoundPulseModule extends DayPulseModule implements PlayerEngine.Observer {

    private static final Logger LOG = Logger.getLogger(SoundPulseModule.class.getName());

    private static final List<String> PRESET_GENRES = List.of(
            "lofi", "chill", "ambient", "jazz", "acoustic", "focus", "news", "pop", "classical");
    private static final List<String> DEFAULT_COUNTRIES = List.of(
            "BD", "United States", "United Kingdom", "Germany", "Canada", "Japan", "France", "India");
    private static final List<String> DEFAULT_LANGUAGES = List.of(
            "bengali", "english", "hindi", "french", "german", "spanish", "japanese");

    private final AppContext context;
    private final PlayerEngine engine;
    private final List<Visualizer> visualizers = List.of(
            new CircularVisualizer(),
            new BarsVisualizer(),
            new WaveVisualizer());
    private final Map<String, Image> logoCache = new ConcurrentHashMap<>();

    private int activeVisualizerIndex = 0;
    private final Canvas visualizerCanvas = new Canvas(340, 150);
    private final TuningDialCanvas tuningDial = new TuningDialCanvas();
    private FrameClock.FrameListener visualizerListener;
    private FadeTransition livePulse;
    private float[] latestSpectrum = new float[64];
    private double visualizerClockSec = 0.0;
    private double visualizerIdleAccum = 0.0;
    private boolean moduleVisible = false;

    private StackPane rootPane;
    private Pane sharedTransitionOverlay;
    private StackPane pendingSharedSourceBadge;
    private String pendingSharedStationKey = "";
    private StackPane artCard;
    private ImageView artImageView;
    private Node artFallbackIcon;
    private Color activeAccentColor = Color.web("#F472B6");
    private String renderedArtKey = "";

    private Circle liveDot;
    private Label liveBadgeLabel;
    private HBox liveBadgePill;
    private Label listeningTimerLabel;
    private Label stationTitleLabel;
    private Label stationMetaLabel;
    private Label streamSongLabel;
    private Chip sourceChip;
    private IconButton favBtn;
    private Button cityMoodBtn;
    private ProgressRing bufferingSpinner;
    private Button retryBtn;
    private Button similarStationBtn;
    private Label statusMessageLabel;

    private Button playPauseBtn;
    private ComboBox<String> sleepCombo;
    private ModernSlider volumeSlider;
    private IconButton muteBtn;

    private VBox eqPanel;
    private ToggleSwitch eqEnabledCheck;
    private ComboBox<EqPreset> eqPresetCombo;
    private final List<ModernSlider> eqSliders = new ArrayList<>();
    private boolean updatingEqUi = false;
    private boolean presetsFirstStaggered = false;
    private boolean genresFirstStaggered = false;
    private final Set<String> firstStaggeredTabs = new HashSet<>();

    private FlowPane presetsBar;
    private AnimatedTabs directoryTabs;
    private String activeDirectoryKey = "forYou";
    private Button refreshDirectoryBtn;

    private ComboBox<StationSort> sortCombo;
    private ToggleSwitch httpsOnlyCheck;
    private ComboBox<String> minBitrateCombo;
    private Label directoryStatusLabel;

    private ListView<Station> forYouListView;
    private ListView<Station> bangladeshListView;
    private ListView<Station> genresListView;
    private ListView<Station> countriesListView;
    private ListView<Station> languagesListView;
    private ListView<Station> searchListView;
    private ListView<Station> favoritesListView;
    private ListView<Station> historyListView;

    private ComboBox<String> countryFacetCombo;
    private ComboBox<String> languageFacetCombo;
    private TextField searchField;
    private String selectedGenre = "lofi";
    private final List<Button> genreButtons = new ArrayList<>();

    private MoodProfile latestCityMood;
    private Station lastFailedStation;
    private Task<List<Station>> activeDirectoryTask;
    private Task<Void> activeMoodTask;

    public SoundPulseModule(AppContext context) {
        super(
                "soundpulse",
                "SoundPulse",
                "Live internet radio tuner, presets, 10-band EQ, and spectrum visualizer",
                "chip-rose");
        this.context = context;
        this.engine = context.getPlayerEngine();
        this.engine.addObserver(this);

        this.context.getEventBus().subscribe(DayPulseEvent.SettingsChanged.class,
                e -> Platform.runLater(() -> {
                    refreshCityMoodBadge();
                    syncVisualizerLoopState();
                    refreshAllLocalStationLists();
                }));
        this.context.getEventBus().subscribe(DayPulseEvent.WeatherUpdated.class,
                e -> Platform.runLater(this::refreshCityMoodBadge));
        this.context.getEventBus().subscribe(DayPulseEvent.DemoOverridesChanged.class,
                e -> Platform.runLater(() -> {
                    refreshCityMoodBadge();
                    refreshAllLocalStationLists();
                }));
        this.context.getEventBus().subscribe(DayPulseEvent.MoodSoundtrackRequested.class,
                e -> Platform.runLater(() -> handleExternalTuneRequest(e)));
    }

    @Override
    public Node createIcon() {
        return SvgIcons.sized(SvgIcons.Icon.RADIO, 20);
    }

    @Override
    protected Node buildView() {
        VBox page = new VBox(10);
        page.setMaxWidth(1120);
        page.setPadding(new Insets(2, 0, 8, 0));

        presetsBar = buildPresetsBar();
        HBox columns = new HBox(16, buildNowPlayingCard(), buildBrowserCard());
        columns.setAlignment(Pos.TOP_CENTER);
        VBox.setVgrow(columns, Priority.ALWAYS);

        page.getChildren().addAll(presetsBar, columns);

        sharedTransitionOverlay = new Pane();
        sharedTransitionOverlay.setManaged(true);
        sharedTransitionOverlay.setMouseTransparent(true);
        sharedTransitionOverlay.setPickOnBounds(false);

        rootPane = new StackPane(page, sharedTransitionOverlay);
        rootPane.setAlignment(Pos.TOP_CENTER);
        attachPresetKeyboardHandler(rootPane);

        setupVisualizerLoop();
        refreshCityMoodBadge();
        refreshPresetsBar();
        refreshFavoritesAndHistory();
        syncPlayerUi(engine.getState(), engine.getCurrentStation().orElse(null));
        syncStreamMetadata(engine.getStreamTitle());
        return rootPane;
    }

    @Override
    public void onShow() {
        moduleVisible = true;
        syncVisualizerLoopState();
        tuningDial.startAnimation();
        updateLiveBadge(engine.getState());
        refreshCityMoodBadge();
        refreshPresetsBar();
        refreshFavoritesAndHistory();
        refreshActiveDirectoryTab();
        if (rootPane != null && rootPane.getScene() != null) {
            rootPane.requestFocus();
        }
    }

    @Override
    public void onHide() {
        moduleVisible = false;
        FrameClock.getInstance().unregister(visualizerListener);
        tuningDial.stopAnimation();
        if (livePulse != null) {
            livePulse.stop();
        }
        cancelBackgroundTasks();
    }

    @Override
    public DigestSection toDigestSection() {
        DailyRecord today = context.getStreakTracker().getTodayRecord();
        long mins = today.listeningSeconds() / 60L;
        int stationsCount = today.stationsListenedCount();
        String topStation = today.topStationName();
        Optional<Station> cur = engine.getCurrentStation();

        String currentLine = cur.map(s -> s.name() + " (" + s.country() + " · " + s.badgeSummary() + ")")
                .orElse("No live station tuned yet");
        String topStr = topStation.isBlank() ? (cur.map(Station::name).orElse("—")) : topStation;

        StringBuilder html = new StringBuilder();
        html.append("<p>Stations listened today: <strong>").append(stationsCount)
                .append("</strong> &middot; Listening: <strong>").append(mins).append(" min</strong>")
                .append(" (10 min daily streak goal)</p>");
        html.append("<p>Top station: <strong>").append(HtmlEscape.escape(topStr))
                .append("</strong> &middot; Favorites: ").append(context.getStationVaultStore().getFavorites().size())
                .append("</p>");
        html.append("<p>Active / Last tuned: ").append(HtmlEscape.escape(currentLine)).append("</p>");

        String plain = stationsCount + " station(s) · " + mins + " min · Top: " + topStr;
        return new DigestSection("soundpulse", "SoundPulse Radio", "#F472B6", html.toString(), plain, 5);
    }

    @Override
    public void onStateChanged(PlayerState state, Station currentStation) {
        Platform.runLater(() -> {
            syncPlayerUi(state, currentStation);
            refreshPresetsBar();
            refreshFavoritesAndHistory();
        });
    }

    @Override
    public void onListeningTick(long sessionListeningSeconds) {
        Platform.runLater(() -> {
            if (listeningTimerLabel != null) {
                listeningTimerLabel.setText("Listening " + formatSeconds(sessionListeningSeconds));
            }
        });
    }

    @Override
    public void onSpectrum(float[] normalizedBands) {
        if (normalizedBands != null) {
            this.latestSpectrum = normalizedBands;
        }
    }

    @Override
    public void onStatusMessage(String message) {
        Platform.runLater(() -> {
            if (statusMessageLabel != null) {
                boolean hasText = message != null && !message.isBlank();
                statusMessageLabel.setText(hasText ? message : "");
                statusMessageLabel.setVisible(hasText);
                statusMessageLabel.setManaged(hasText);
            }
        });
    }

    @Override
    public void onStreamMetadataChanged(String nowPlayingText) {
        Platform.runLater(() -> syncStreamMetadata(nowPlayingText));
    }

    @Override
    public void onReconnectExhausted(Station failedStation, String reason) {
        Platform.runLater(() -> {
            this.lastFailedStation = failedStation;
            if (similarStationBtn != null) {
                similarStationBtn.setVisible(true);
                similarStationBtn.setManaged(true);
            }
            onStatusMessage("Stream unreachable after 5 attempts — try a similar station.");
        });
    }

    private FlowPane buildPresetsBar() {
        FlowPane bar = new FlowPane(8, 6);
        bar.getStyleClass().add("glass-card-subtle");
        bar.setAlignment(Pos.CENTER_LEFT);
        bar.setPadding(new Insets(7, 12, 7, 12));

        Label lbl = new Label("Presets (1–6):");
        lbl.getStyleClass().addAll("type-12", "text-muted");
        lbl.setMinWidth(Region.USE_PREF_SIZE);
        bar.getChildren().add(lbl);
        return bar;
    }

    private void refreshPresetsBar() {
        if (presetsBar == null) {
            return;
        }
        Node headerLbl = presetsBar.getChildren().get(0);
        presetsBar.getChildren().setAll(headerLbl);
        List<Station> presets = context.getStationVaultStore().getPresets();
        boolean offline = isOffline();
        for (int i = 0; i < 6; i++) {
            int slot = i + 1;
            Station s = i < presets.size() ? presets.get(i) : null;
            Button btn = new Button(s != null ? slot + ": " + truncate(s.name(), 16) : slot + ": Empty");
            btn.getStyleClass().addAll("chip-btn", "type-12");
            btn.setMinWidth(Region.USE_PREF_SIZE);
            btn.setDisable(s == null || offline);
            if (offline && s != null) {
                btn.setOpacity(0.55);
                btn.setTooltip(ModernTooltip.create(s.name() + " (Offline — reconnect to stream)"));
            } else if (s != null) {
                btn.setTooltip(ModernTooltip.create("Key " + slot + " — Tune " + s.name()));
            }
            btn.setAccessibleText(s != null ? "Preset " + slot + ": " + s.name() : "Preset slot " + slot + " empty");
            if (s != null) {
                btn.setOnAction(e -> engine.tune(s));
            }
            presetsBar.getChildren().add(btn);
        }
        if (moduleVisible && !presetsFirstStaggered && presetsBar.getChildren().size() > 1) {
            presetsFirstStaggered = true;
            Motion.stagger(presetsBar.getChildren().subList(1, presetsBar.getChildren().size()));
        }
    }

    private Card buildNowPlayingCard() {
        Card card = new Card(10);
        card.setPrefWidth(445);
        card.setMinWidth(385);
        card.setMaxWidth(465);

        FlowPane topBar = new FlowPane(6, 6);
        topBar.setAlignment(Pos.CENTER_LEFT);

        SegmentedControl<Integer> visControl = new SegmentedControl<>(List.of(
                new SegmentedControl.Segment<>(0, "Circular"),
                new SegmentedControl.Segment<>(1, "Bars"),
                new SegmentedControl.Segment<>(2, "Wave")
        ));
        visControl.setAccentTone(ModernSlider.AccentTone.ROSE);
        visControl.selectIndex(activeVisualizerIndex);
        visControl.selectedValueProperty().addListener((o, ov, nv) -> {
            if (nv != null) {
                activeVisualizerIndex = nv;
                drawVisualizerFrame();
            }
        });

        cityMoodBtn = new Button("Mood: Chill");
        cityMoodBtn.setMinWidth(Region.USE_PREF_SIZE);
        cityMoodBtn.setAccessibleText("Tune city weather mood station");
        cityMoodBtn.getStyleClass().addAll("chip-btn", "chip-amber", "type-12");
        cityMoodBtn.setTooltip(ModernTooltip.create("Tune top-rated working station for current city weather"));
        cityMoodBtn.setOnAction(e -> {
            if (latestCityMood != null) {
                tuneMoodStation(latestCityMood);
            }
        });

        Button eqToggleBtn = new Button("EQ");
        eqToggleBtn.setGraphic(SvgIcons.sized(SvgIcons.Icon.SLIDERS, 13));
        eqToggleBtn.setGraphicTextGap(5);
        eqToggleBtn.setMinWidth(Region.USE_PREF_SIZE);
        eqToggleBtn.setAccessibleText("Toggle graphic equalizer");
        eqToggleBtn.getStyleClass().addAll("chip-btn", "type-12");
        eqToggleBtn.setTooltip(ModernTooltip.create("Toggle 5-Band Equalizer"));
        eqToggleBtn.setOnAction(e -> {
            boolean next = !eqPanel.isVisible();
            eqPanel.setVisible(next);
            eqPanel.setManaged(next);
            if (next) {
                Motion.fadeIn(eqPanel, Motion.FAST, null);
            }
        });
        topBar.getChildren().addAll(visControl, eqToggleBtn, cityMoodBtn);

        artFallbackIcon = SvgIcons.sized(SvgIcons.Icon.RADIO, 28);
        artImageView = new ImageView();
        artImageView.setFitWidth(104);
        artImageView.setFitHeight(104);
        artImageView.setPreserveRatio(false);
        artImageView.setVisible(false);
        Rectangle artClip = new Rectangle(104, 104);
        artClip.setArcWidth(18);
        artClip.setArcHeight(18);
        artImageView.setClip(artClip);

        artCard = new StackPane(artFallbackIcon, artImageView);
        artCard.setMinSize(104, 104);
        artCard.setPrefSize(104, 104);
        artCard.setMaxSize(104, 104);
        artCard.setStyle("-fx-background-radius: 18px; -fx-background-color: linear-gradient(to bottom right, #F472B6, #A78BFA);");

        StackPane visPane = new StackPane(visualizerCanvas);
        visPane.setMinSize(120, 104);
        visPane.setPrefHeight(110);
        visualizerCanvas.setManaged(false);
        visPane.widthProperty().addListener((o, ov, nv) -> {
            visualizerCanvas.setWidth(Math.max(1.0, nv.doubleValue()));
            drawVisualizerFrame();
        });
        visPane.heightProperty().addListener((o, ov, nv) -> {
            visualizerCanvas.setHeight(Math.max(1.0, nv.doubleValue()));
            drawVisualizerFrame();
        });

        HBox stageRow = new HBox(14, artCard, visPane);
        stageRow.setAlignment(Pos.CENTER_LEFT);
        HBox.setHgrow(visPane, Priority.ALWAYS);

        liveDot = new Circle(4.5, Color.web("#FF7A7A"));
        liveBadgeLabel = new Label("IDLE");
        liveBadgeLabel.getStyleClass().add("chip-label");
        liveBadgePill = new HBox(6, liveDot, liveBadgeLabel);
        liveBadgePill.getStyleClass().addAll("chip", "chip-coral");
        liveBadgePill.setPadding(new Insets(3, 10, 3, 9));
        liveBadgePill.setAlignment(Pos.CENTER_LEFT);
        liveBadgePill.setMinWidth(Region.USE_PREF_SIZE);
        liveBadgePill.setMaxWidth(Region.USE_PREF_SIZE);

        livePulse = new FadeTransition(Duration.millis(850), liveDot);
        livePulse.setFromValue(0.35);
        livePulse.setToValue(1.0);
        livePulse.setAutoReverse(true);
        livePulse.setCycleCount(Animation.INDEFINITE);

        listeningTimerLabel = new Label("Listening 0:00");
        listeningTimerLabel.getStyleClass().addAll("type-12", "text-muted");
        listeningTimerLabel.setMinWidth(Region.USE_PREF_SIZE);

        Region liveSpacer = new Region();
        HBox.setHgrow(liveSpacer, Priority.ALWAYS);
        HBox liveRow = new HBox(8, liveBadgePill, liveSpacer, listeningTimerLabel);
        liveRow.setAlignment(Pos.CENTER_LEFT);

        stationTitleLabel = new Label("Choose any live radio station");
        stationTitleLabel.getStyleClass().addAll("font-serif", "type-20");
        stationTitleLabel.setWrapText(true);
        stationTitleLabel.setMinHeight(Region.USE_PREF_SIZE);

        stationMetaLabel = new Label("Radio Browser · Bundled Curated Stations");
        stationMetaLabel.getStyleClass().addAll("type-12", "text-muted");
        stationMetaLabel.setWrapText(true);
        stationMetaLabel.setMinHeight(Region.USE_PREF_SIZE);

        streamSongLabel = new Label("");
        streamSongLabel.getStyleClass().addAll("type-12", "text-muted");
        streamSongLabel.setVisible(false);
        streamSongLabel.setManaged(false);
        streamSongLabel.setWrapText(true);
        streamSongLabel.setMinHeight(Region.USE_PREF_SIZE);

        sourceChip = new Chip("Idle", "chip-rose", null);
        sourceChip.setMinWidth(Region.USE_PREF_SIZE);
        favBtn = new IconButton(SvgIcons.Icon.HEART, "Favorite Station", "Add/Remove Favorite");
        favBtn.setMinWidth(Region.USE_PREF_SIZE);
        favBtn.setOnAction(e -> toggleFavoriteCurrent());

        bufferingSpinner = new ProgressRing(20);
        bufferingSpinner.setStrokeWidth(2.4);
        bufferingSpinner.setAccentTone(ModernSlider.AccentTone.ROSE);
        bufferingSpinner.setProgress(-1);
        bufferingSpinner.setVisible(false);
        bufferingSpinner.setManaged(false);

        retryBtn = new Button("Retry");
        retryBtn.getStyleClass().addAll("chip-btn", "type-12");
        retryBtn.setMinWidth(Region.USE_PREF_SIZE);
        retryBtn.setVisible(false);
        retryBtn.setManaged(false);
        retryBtn.setOnAction(e -> engine.retryCurrent());

        similarStationBtn = new Button("Try a similar station");
        similarStationBtn.getStyleClass().addAll("chip-btn", "chip-amber", "type-12");
        similarStationBtn.setMinWidth(Region.USE_PREF_SIZE);
        similarStationBtn.setVisible(false);
        similarStationBtn.setManaged(false);
        similarStationBtn.setOnAction(e -> trySimilarStation());

        FlowPane badgeRow = new FlowPane(8, 6, sourceChip, favBtn, bufferingSpinner, retryBtn, similarStationBtn);
        badgeRow.setAlignment(Pos.CENTER_LEFT);

        statusMessageLabel = new Label("");
        statusMessageLabel.getStyleClass().addAll("type-12", "text-muted");
        statusMessageLabel.setWrapText(true);
        statusMessageLabel.setMinHeight(Region.USE_PREF_SIZE);
        statusMessageLabel.setVisible(false);
        statusMessageLabel.setManaged(false);

        playPauseBtn = new Button();
        playPauseBtn.getStyleClass().add("dp-primary-btn");
        playPauseBtn.setMinWidth(Region.USE_PREF_SIZE);
        playPauseBtn.setAccessibleText("Play or Pause Radio");
        playPauseBtn.setGraphic(SvgIcons.sized(SvgIcons.Icon.PLAY, 16));
        playPauseBtn.setOnAction(e -> engine.togglePlayPause());
        MotionTokens.installPressScale(playPauseBtn, () -> context.getMotionSettings().isReduceMotion());

        muteBtn = new IconButton(SvgIcons.Icon.VOLUME, "Mute", "Mute / Unmute (M)");
        muteBtn.setIcon(engine.isMuted() ? SvgIcons.Icon.VOLUME_MUTE : SvgIcons.Icon.VOLUME, 15);
        muteBtn.setOnAction(e -> {
            engine.toggleMute();
            muteBtn.setIcon(engine.isMuted() ? SvgIcons.Icon.VOLUME_MUTE : SvgIcons.Icon.VOLUME, 15);
        });

        volumeSlider = new ModernSlider(0, 1, engine.getVolume());
        volumeSlider.setAccentTone(ModernSlider.AccentTone.ROSE);
        volumeSlider.setValueFormatter(v -> Math.round(v * 100.0) + "%");
        volumeSlider.setAccessibleText("Radio volume");
        volumeSlider.setPrefWidth(108);
        volumeSlider.setMinWidth(82);
        volumeSlider.valueProperty().addListener((o, ov, nv) -> engine.setVolume(nv.doubleValue()));

        sleepCombo = new ModernComboBox<>(FXCollections.observableArrayList(
                "Sleep: Off", "Sleep: 15m", "Sleep: 30m", "Sleep: 45m", "Sleep: 60m"));
        sleepCombo.setMinWidth(Region.USE_PREF_SIZE);
        sleepCombo.setAccessibleText("Radio sleep timer");
        sleepCombo.setValue("Sleep: Off");
        sleepCombo.setOnAction(e -> applySleepSelection());

        Region ctrlSpacer = new Region();
        HBox.setHgrow(ctrlSpacer, Priority.ALWAYS);
        HBox controlsRow = new HBox(8, playPauseBtn, muteBtn, volumeSlider, ctrlSpacer, sleepCombo);
        controlsRow.setAlignment(Pos.CENTER_LEFT);

        eqPanel = buildEqPanel();
        eqPanel.setVisible(false);
        eqPanel.setManaged(false);

        Label legalNote = new Label("Live streaming only — never downloaded or recorded · Attribution: Radio Browser API");
        legalNote.getStyleClass().addAll("type-12", "text-subtle");
        legalNote.setWrapText(true);
        legalNote.setMinHeight(Region.USE_PREF_SIZE);

        card.getChildren().addAll(
                topBar, stageRow, tuningDial, liveRow, stationTitleLabel, stationMetaLabel,
                streamSongLabel, badgeRow, statusMessageLabel, controlsRow, eqPanel, legalNote);
        return card;
    }

    private VBox buildEqPanel() {
        VBox box = new VBox(8);
        box.getStyleClass().add("glass-card-subtle");

        eqEnabledCheck = new ToggleSwitch("EQ On");
        eqEnabledCheck.setAccentTone(ModernSlider.AccentTone.ROSE);
        eqEnabledCheck.setSelected(engine.getEqualizer().isEnabled());
        eqEnabledCheck.setOnAction(e -> engine.setEqualizerEnabled(eqEnabledCheck.isSelected()));

        eqPresetCombo = new ModernComboBox<>(FXCollections.observableArrayList(EqPreset.values()));
        eqPresetCombo.setValue(engine.getEqualizer().getPreset());
        eqPresetCombo.setOnAction(e -> {
            if (!updatingEqUi && eqPresetCombo.getValue() != EqPreset.CUSTOM) {
                engine.applyEqualizerPreset(eqPresetCombo.getValue());
                syncEqSlidersFromEngine();
            }
        });

        HBox eqTop = new HBox(10, eqEnabledCheck, eqPresetCombo);
        eqTop.setAlignment(Pos.CENTER_LEFT);

        HBox bandsRow = new HBox(4);
        bandsRow.setPadding(new Insets(4, 2, 2, 16));
        bandsRow.setAlignment(Pos.CENTER);
        eqSliders.clear();
        double[] gains = engine.getEqualizer().getBandGains();
        for (int i = 0; i < Equalizer.BAND_COUNT; i++) {
            int idx = i;
            ModernSlider s = new ModernSlider(Equalizer.MIN_GAIN_DB, Equalizer.MAX_GAIN_DB, gains[i]);
            s.setOrientation(Orientation.VERTICAL);
            s.setEqCenterZero(true);
            s.setAccentTone(ModernSlider.AccentTone.ROSE);
            s.setMajorTickUnit(6.0);
            s.setShowTickMarks(true);
            s.setShowTickLabels(i == 0);
            s.setValueSuffix(" dB");
            s.setPrefHeight(112);
            s.setAccessibleText("Equalizer band " + Equalizer.BAND_LABELS[i] + " Hz");
            s.valueProperty().addListener((o, ov, nv) -> {
                if (!updatingEqUi) {
                    engine.setEqualizerBand(idx, nv.doubleValue());
                    updatingEqUi = true;
                    eqPresetCombo.setValue(EqPreset.CUSTOM);
                    updatingEqUi = false;
                }
            });
            eqSliders.add(s);
            Label freqLbl = new Label(Equalizer.BAND_LABELS[i]);
            freqLbl.getStyleClass().addAll("type-12", "text-subtle");
            VBox col = new VBox(4, s, freqLbl);
            col.setAlignment(Pos.CENTER);
            bandsRow.getChildren().add(col);
        }
        box.getChildren().addAll(eqTop, bandsRow);
        return box;
    }

    private Card buildBrowserCard() {
        Card card = new Card(10);
        HBox.setHgrow(card, Priority.ALWAYS);
        card.setMinWidth(420);
        card.setMaxWidth(Double.MAX_VALUE);

        sortCombo = new ModernComboBox<>(FXCollections.observableArrayList(StationSort.values()));
        sortCombo.setMinWidth(Region.USE_PREF_SIZE);
        sortCombo.setAccessibleText("Sort radio stations");
        sortCombo.setValue(StationSort.VOTES);
        sortCombo.setOnAction(e -> refreshActiveDirectoryTab());

        httpsOnlyCheck = new ToggleSwitch("HTTPS only");
        httpsOnlyCheck.setAccentTone(ModernSlider.AccentTone.MINT);
        httpsOnlyCheck.setMinWidth(Region.USE_PREF_SIZE);
        httpsOnlyCheck.setSelected(true);
        httpsOnlyCheck.setAccessibleText("Prefer HTTPS radio streams only");
        httpsOnlyCheck.setOnAction(e -> refreshActiveDirectoryTab());

        minBitrateCombo = new ModernComboBox<>(FXCollections.observableArrayList(
                "Any kbps", "64+ kbps", "128+ kbps", "192+ kbps"));
        minBitrateCombo.setMinWidth(Region.USE_PREF_SIZE);
        minBitrateCombo.setAccessibleText("Minimum bitrate filter");
        minBitrateCombo.setValue("Any kbps");
        minBitrateCombo.setOnAction(e -> refreshActiveDirectoryTab());

        refreshDirectoryBtn = new Button("Refresh");
        refreshDirectoryBtn.setGraphic(SvgIcons.sized(SvgIcons.Icon.REFRESH, 13));
        refreshDirectoryBtn.setGraphicTextGap(5);
        refreshDirectoryBtn.getStyleClass().addAll("dp-secondary-btn", "type-12");
        refreshDirectoryBtn.setMinWidth(Region.USE_PREF_SIZE);
        refreshDirectoryBtn.setOnAction(e -> refreshActiveDirectoryTab());

        FlowPane filterBar = new FlowPane(8, 6, sortCombo, httpsOnlyCheck, minBitrateCombo, refreshDirectoryBtn);
        filterBar.setAlignment(Pos.CENTER_LEFT);

        directoryStatusLabel = new Label("Live Radio Browser directory · Playable MP3 / AAC / HLS streams");
        directoryStatusLabel.getStyleClass().addAll("type-12", "text-muted");
        directoryStatusLabel.setWrapText(true);
        directoryStatusLabel.setMinHeight(Region.USE_PREF_SIZE);

        forYouListView = createStationListView("Loading mood stations...");
        bangladeshListView = createStationListView("Loading Bangladesh stations...");
        genresListView = createStationListView("Select a tag above...");
        countriesListView = createStationListView("Choose a country above...");
        languagesListView = createStationListView("Choose a language above...");
        searchListView = createStationListView("Enter keywords to search global stations...");
        favoritesListView = createStationListView("No favorite stations yet — click the heart button on any station card.");
        historyListView = createStationListView("No tuned station history yet.");

        directoryTabs = new AnimatedTabs();
        directoryTabs.getStyleClass().add("animated-tabs-compact");
        directoryTabs.setAccentTone(ModernSlider.AccentTone.ROSE);
        VBox.setVgrow(directoryTabs, Priority.ALWAYS);
        directoryTabs.setTabs(List.of(
                new AnimatedTabs.TabSpec("forYou", "For You", wrapList(forYouListView)),
                new AnimatedTabs.TabSpec("bangladesh", "Bangladesh", wrapList(bangladeshListView)),
                new AnimatedTabs.TabSpec("genres", "Genres", buildGenresPane()),
                new AnimatedTabs.TabSpec("countries", "Countries", buildCountriesPane()),
                new AnimatedTabs.TabSpec("languages", "Languages", buildLanguagesPane()),
                new AnimatedTabs.TabSpec("search", "Search", buildSearchPane()),
                new AnimatedTabs.TabSpec("favorites", "Favorites", buildFavoritesPane()),
                new AnimatedTabs.TabSpec("history", "History", buildHistoryPane())
        ));
        directoryTabs.selectedTabIdProperty().addListener((o, ov, nv) -> {
            if (nv != null) {
                activeDirectoryKey = nv;
                refreshActiveDirectoryTab();
            }
        });

        card.getChildren().addAll(filterBar, directoryStatusLabel, directoryTabs);
        return card;
    }

    private void selectDirectoryTab(String key, boolean fetch) {
        activeDirectoryKey = key;
        if (directoryTabs != null) {
            directoryTabs.selectTab(key);
        }
        if (fetch) {
            refreshActiveDirectoryTab();
        }
    }

    private VBox buildGenresPane() {
        FlowPane chips = new FlowPane(6, 6);
        genreButtons.clear();
        for (String tag : PRESET_GENRES) {
            Button btn = new Button(tag);
            btn.getStyleClass().addAll("chip-btn", "type-12");
            btn.setMinWidth(Region.USE_PREF_SIZE);
            btn.setOnAction(e -> {
                selectedGenre = tag;
                updateGenreChipStyles();
                loadStationsAsync(buildQuery(tag, "", "", ""), genresListView, "genre '" + tag + "'");
            });
            genreButtons.add(btn);
            chips.getChildren().add(btn);
        }
        updateGenreChipStyles();
        if (!genresFirstStaggered && !chips.getChildren().isEmpty()) {
            genresFirstStaggered = true;
            Motion.stagger(chips.getChildren());
        }
        VBox box = new VBox(8, chips, genresListView);
        box.setPadding(new Insets(6, 0, 0, 0));
        VBox.setVgrow(genresListView, Priority.ALWAYS);
        return box;
    }

    private VBox buildCountriesPane() {
        countryFacetCombo = new ModernComboBox<>(FXCollections.observableArrayList(DEFAULT_COUNTRIES));
        countryFacetCombo.setMinWidth(Region.USE_PREF_SIZE);
        countryFacetCombo.setAccessibleText("Select country");
        countryFacetCombo.setValue("United States");
        countryFacetCombo.setOnAction(e -> refreshActiveDirectoryTab());
        loadFacetsAsync("/json/countries", 40, DEFAULT_COUNTRIES, countryFacetCombo);
        VBox box = new VBox(8, countryFacetCombo, countriesListView);
        box.setPadding(new Insets(6, 0, 0, 0));
        VBox.setVgrow(countriesListView, Priority.ALWAYS);
        return box;
    }

    private VBox buildLanguagesPane() {
        languageFacetCombo = new ModernComboBox<>(FXCollections.observableArrayList(DEFAULT_LANGUAGES));
        languageFacetCombo.setMinWidth(Region.USE_PREF_SIZE);
        languageFacetCombo.setAccessibleText("Select language");
        languageFacetCombo.setValue("english");
        languageFacetCombo.setOnAction(e -> refreshActiveDirectoryTab());
        loadFacetsAsync("/json/languages", 35, DEFAULT_LANGUAGES, languageFacetCombo);
        VBox box = new VBox(8, languageFacetCombo, languagesListView);
        box.setPadding(new Insets(6, 0, 0, 0));
        VBox.setVgrow(languagesListView, Priority.ALWAYS);
        return box;
    }

    private VBox buildSearchPane() {
        searchField = new TextField();
        searchField.setPromptText("Search station names worldwide (e.g. SomaFM, Dhaka, Jazz)...");
        searchField.getStyleClass().add("dp-field");
        searchField.setOnAction(e -> refreshActiveDirectoryTab());

        Button goBtn = new Button("Search");
        goBtn.getStyleClass().addAll("dp-primary-btn", "type-12");
        goBtn.setMinWidth(Region.USE_PREF_SIZE);
        goBtn.setOnAction(e -> refreshActiveDirectoryTab());

        HBox row = new HBox(8, searchField, goBtn);
        HBox.setHgrow(searchField, Priority.ALWAYS);
        VBox box = new VBox(8, row, searchListView);
        box.setPadding(new Insets(6, 0, 0, 0));
        VBox.setVgrow(searchListView, Priority.ALWAYS);
        return box;
    }

    private VBox buildFavoritesPane() {
        Button exportBtn = new Button("Export .m3u");
        exportBtn.getStyleClass().addAll("dp-secondary-btn", "type-12");
        exportBtn.setMinWidth(Region.USE_PREF_SIZE);
        exportBtn.setOnAction(e -> exportFavoritesM3u());

        Button importBtn = new Button("Import .m3u");
        importBtn.getStyleClass().addAll("dp-secondary-btn", "type-12");
        importBtn.setMinWidth(Region.USE_PREF_SIZE);
        importBtn.setOnAction(e -> importFavoritesM3u());

        HBox row = new HBox(8, exportBtn, importBtn);
        VBox box = new VBox(8, favoritesListView, row);
        box.setPadding(new Insets(6, 0, 0, 0));
        VBox.setVgrow(favoritesListView, Priority.ALWAYS);
        return box;
    }

    private VBox buildHistoryPane() {
        Button clearBtn = new Button("Clear History");
        clearBtn.getStyleClass().addAll("dp-secondary-btn", "type-12");
        clearBtn.setMinWidth(Region.USE_PREF_SIZE);
        clearBtn.setOnAction(e -> {
            try {
                context.getStationVaultStore().clearHistory();
                refreshFavoritesAndHistory();
            } catch (VaultException ex) {
                onStatusMessage(ex.getMessage());
            }
        });
        VBox box = new VBox(8, historyListView, clearBtn);
        box.setPadding(new Insets(6, 0, 0, 0));
        VBox.setVgrow(historyListView, Priority.ALWAYS);
        return box;
    }

    private VBox wrapList(ListView<Station> list) {
        VBox box = new VBox(list);
        box.setPadding(new Insets(6, 0, 0, 0));
        VBox.setVgrow(list, Priority.ALWAYS);
        return box;
    }

    private ListView<Station> createStationListView(String placeholder) {
        ListView<Station> lv = new ListView<>();
        lv.setPrefHeight(245);
        lv.setMinHeight(175);
        lv.setPlaceholder(StateBanner.placeholder(placeholder));
        lv.setCellFactory(v -> new StationCell());
        SmoothScroll.attachListView(lv);
        lv.setOnMouseClicked(e -> {
            if (e.getClickCount() >= 2) {
                Station s = lv.getSelectionModel().getSelectedItem();
                if (s != null && !isOffline()) {
                    engine.tune(s);
                } else if (s != null && isOffline()) {
                    onStatusMessage("Offline mode active — reconnect to tune live radio.");
                }
            }
        });
        return lv;
    }

    private void refreshActiveDirectoryTab() {
        if (directoryTabs == null) {
            return;
        }
        switch (activeDirectoryKey) {
            case "forYou" -> {
                String tag = latestCityMood != null ? latestCityMood.primaryTag() : "chill";
                loadStationsAsync(buildQuery(tag, "", "", ""), forYouListView, "For You (" + tag + ")");
            }
            case "bangladesh" -> loadStationsAsync(buildQuery("", "BD", "", ""), bangladeshListView, "Bangladesh");
            case "genres" -> loadStationsAsync(buildQuery(selectedGenre, "", "", ""), genresListView, "genre '" + selectedGenre + "'");
            case "countries" -> {
                if (countryFacetCombo != null && countryFacetCombo.getValue() != null) {
                    String c = countryFacetCombo.getValue();
                    loadStationsAsync(buildQuery("", c, "", ""), countriesListView, "country '" + c + "'");
                }
            }
            case "languages" -> {
                if (languageFacetCombo != null && languageFacetCombo.getValue() != null) {
                    String l = languageFacetCombo.getValue();
                    loadStationsAsync(buildQuery("", "", l, ""), languagesListView, "language '" + l + "'");
                }
            }
            case "search" -> {
                String q = searchField != null ? searchField.getText() : "";
                if (q != null && !q.isBlank()) {
                    loadStationsAsync(buildQuery("", "", "", q), searchListView, "search '" + q.trim() + "'");
                }
            }
            case "favorites", "history" -> refreshFavoritesAndHistory();
            default -> {
            }
        }
    }

    private StationQuery buildQuery(String tag, String country, String language, String text) {
        StationSort sort = sortCombo != null && sortCombo.getValue() != null ? sortCombo.getValue() : StationSort.VOTES;
        boolean httpsOnly = httpsOnlyCheck == null || httpsOnlyCheck.isSelected();
        int minBitrate = 0;
        if (minBitrateCombo != null && minBitrateCombo.getValue() != null) {
            String val = minBitrateCombo.getValue();
            if (val.startsWith("64")) minBitrate = 64;
            else if (val.startsWith("128")) minBitrate = 128;
            else if (val.startsWith("192")) minBitrate = 192;
        }
        return new StationQuery(text, tag, country, language, sort, httpsOnly, minBitrate, 60);
    }

    private void loadStationsAsync(StationQuery query, ListView<Station> targetList, String label) {
        if (activeDirectoryTask != null) {
            activeDirectoryTask.cancel(true);
        }
        if (isOffline()) {
            List<Station> cached = context.getRadioBrowserSource().loadCachedOnly(query);
            List<Station> fallback = cached.isEmpty() ? context.getCuratedStationSource().fetchStations(query) : cached;
            targetList.setItems(FXCollections.observableArrayList(fallback));
            if (moduleVisible) {
                Motion.staggerListViewOnFirstLoad(targetList, firstStaggeredTabs, listKey(targetList));
            }
            directoryStatusLabel.setText("Offline mode — showing " + fallback.size()
                    + " cached/curated station(s) (" + label + ").");
            return;
        }
        directoryStatusLabel.setText("Searching Radio Browser (" + label + ")...");
        Task<List<Station>> task = new Task<>() {
            private boolean curatedFallbackUsed = false;

            @Override
            protected List<Station> call() {
                try {
                    List<Station> live = context.getRadioBrowserSource().fetchStations(query);
                    if (!live.isEmpty()) {
                        return live;
                    }
                } catch (Exception ex) {
                    LOG.log(Level.INFO, "Radio Browser unavailable for " + label + ", falling back cleanly", ex);
                }
                curatedFallbackUsed = true;
                return context.getCuratedStationSource().fetchStations(query);
            }

            @Override
            protected void succeeded() {
                if (this != activeDirectoryTask) {
                    return;
                }
                List<Station> stations = getValue();
                targetList.setItems(FXCollections.observableArrayList(stations));
                if (moduleVisible) {
                    Motion.staggerListViewOnFirstLoad(targetList, firstStaggeredTabs, listKey(targetList));
                }
                if (curatedFallbackUsed) {
                    String checked = context.getCuratedStationSource().getVerifiedOn();
                    directoryStatusLabel.setText("Radio Browser unreachable — showing " + stations.size()
                            + " curated fallback stations (checked " + checked + ").");
                } else {
                    directoryStatusLabel.setText("Loaded " + stations.size() + " playable station(s) for " + label
                            + (query.httpsOnly() ? " · HTTPS only" : ""));
                }
            }
        };
        activeDirectoryTask = task;
        Thread t = new Thread(task, "daypulse-radio-browse");
        t.setDaemon(true);
        t.start();
    }

    private void loadFacetsAsync(String endpoint, int limit, List<String> defaults, ComboBox<String> combo) {
        Thread t = new Thread(() -> {
            List<String> loaded = context.getRadioBrowserSource().fetchTopFacetNames(endpoint, limit, defaults);
            Platform.runLater(() -> {
                String current = combo.getValue();
                combo.setItems(FXCollections.observableArrayList(loaded));
                if (current != null && loaded.contains(current)) {
                    combo.setValue(current);
                } else if (!loaded.isEmpty()) {
                    combo.setValue(loaded.get(0));
                }
            });
        }, "daypulse-radio-facets");
        t.setDaemon(true);
        t.start();
    }

    private void handleExternalTuneRequest(DayPulseEvent.MoodSoundtrackRequested event) {
        if (event.presetSlot() >= 1 && event.presetSlot() <= 6) {
            context.getStationVaultStore().getPresetSlot(event.presetSlot())
                    .ifPresentOrElse(engine::tune,
                            () -> tuneMoodStation(event.mood()));
            return;
        }
        tuneMoodStation(event.mood());
    }

    private void tuneMoodStation(MoodProfile mood) {
        if (mood == null) {
            return;
        }
        if (activeMoodTask != null) {
            activeMoodTask.cancel(true);
        }
        onStatusMessage("Tuning top-rated " + mood.displayLabel() + " station...");
        Task<Void> task = new Task<>() {
            private Station chosen;
            private String source = "Radio Browser";

            @Override
            protected Void call() {
                StationQuery q = new StationQuery("", mood.primaryTag(), "", "", StationSort.VOTES, true, 0, 20);
                try {
                    List<Station> live = context.getRadioBrowserSource().fetchStations(q);
                    if (!live.isEmpty()) {
                        chosen = live.get(0);
                        return null;
                    }
                } catch (Exception ignored) {
                    // Fall back cleanly to curated catalog.
                }
                List<Station> curated = context.getCuratedStationSource().fetchStations(
                        StationQuery.ofMoodTag(mood.primaryTag()));
                if (!curated.isEmpty()) {
                    chosen = curated.get(0);
                    source = "Curated Catalog";
                }
                return null;
            }

            @Override
            protected void succeeded() {
                if (this == activeMoodTask && chosen != null) {
                    engine.tune(chosen);
                    onStatusMessage("Tuned " + chosen.name() + " (" + mood.displayLabel() + " via " + source + ")");
                }
            }
        };
        activeMoodTask = task;
        Thread t = new Thread(task, "daypulse-mood-radio");
        t.setDaemon(true);
        t.start();
    }

    private void trySimilarStation() {
        Station ref = lastFailedStation != null ? lastFailedStation : engine.getCurrentStation().orElse(null);
        String tag = "";
        String country = "";
        if (ref != null) {
            if (!ref.tags().isBlank()) {
                tag = ref.tags().split(",")[0].trim();
            } else if (!ref.country().isBlank()) {
                country = ref.country();
            }
        }
        StationQuery q = new StationQuery("", tag, country, "", StationSort.VOTES, false, 0, 20);
        String failedKey = ref != null ? ref.canonicalStreamKey() : "";

        Thread t = new Thread(() -> {
            List<Station> pool = List.of();
            try {
                pool = context.getRadioBrowserSource().fetchStations(q);
            } catch (Exception ignored) {
                // Fallback below.
            }
            if (pool.isEmpty()) {
                pool = context.getCuratedStationSource().fetchStations(q);
            }
            if (pool.isEmpty()) {
                pool = context.getCuratedStationSource().getAllBundled();
            }
            Optional<Station> replacement = pool.stream()
                    .filter(s -> !s.canonicalStreamKey().equals(failedKey))
                    .findFirst();
            Platform.runLater(() -> {
                if (replacement.isPresent()) {
                    similarStationBtn.setVisible(false);
                    similarStationBtn.setManaged(false);
                    engine.tune(replacement.get());
                } else {
                    onStatusMessage("No alternate similar station found right now.");
                }
            });
        }, "daypulse-similar-radio");
        t.setDaemon(true);
        t.start();
    }

    private void syncPlayerUi(PlayerState state, Station station) {
        if (stationTitleLabel == null) {
            return;
        }
        if (station == null) {
            stationTitleLabel.setText("Choose any live radio station");
            stationMetaLabel.setText("Radio Browser · Bundled Curated Stations");
            sourceChip.setText("Idle");
            favBtn.setDisable(true);
            renderedArtKey = "";
            resetFallbackArt("DayPulse");
        } else {
            stationTitleLabel.setText(station.name());
            stationMetaLabel.setText(station.subtitle()
                    + (station.tags().isBlank() ? "" : " · " + truncate(station.tags(), 48)));
            sourceChip.setText(station.badgeSummary());
            favBtn.setDisable(false);
            String key = station.canonicalStreamKey();
            if (!key.equals(renderedArtKey)) {
                renderedArtKey = key;
                StackPane sharedSrc = pendingSharedSourceBadge;
                String sharedKey = pendingSharedStationKey;
                pendingSharedSourceBadge = null;
                pendingSharedStationKey = "";
                updateArtworkForStation(station);
                if (moduleVisible && artCard != null) {
                    boolean canShare = sharedSrc != null && key.equals(sharedKey);
                    Motion.sharedElementExpand(
                            sharedTransitionOverlay,
                            canShare ? sharedSrc : null,
                            artCard,
                            canShare ? createSharedArtPreview(station) : null,
                            Motion.BASE,
                            null);
                }
            }
        }

        syncFavoriteButton();
        tuningDial.updateState(station, state,
                context.getMotionSettings().isReduceMotion() || Motion.isReduceMotion(),
                context.resolveActiveThemeMode());
        updateLiveBadge(state);

        boolean active = state == PlayerState.PLAYING || state == PlayerState.BUFFERING || state == PlayerState.LOADING;
        playPauseBtn.setGraphic(SvgIcons.sized(active ? SvgIcons.Icon.PAUSE : SvgIcons.Icon.PLAY, 16));

        boolean buffering = state == PlayerState.BUFFERING || state == PlayerState.LOADING;
        bufferingSpinner.setVisible(buffering);
        bufferingSpinner.setManaged(buffering);

        boolean hasErr = state == PlayerState.ERROR;
        retryBtn.setVisible(hasErr);
        retryBtn.setManaged(hasErr);
        if (state == PlayerState.PLAYING) {
            similarStationBtn.setVisible(false);
            similarStationBtn.setManaged(false);
            lastFailedStation = null;
        }

        if (listeningTimerLabel != null) {
            listeningTimerLabel.setText("Listening " + formatSeconds(engine.getSessionListeningSeconds()));
        }
        muteBtn.setIcon(engine.isMuted() ? SvgIcons.Icon.VOLUME_MUTE : SvgIcons.Icon.VOLUME, 15);
    }

    private void syncStreamMetadata(String title) {
        if (streamSongLabel == null) {
            return;
        }
        boolean show = title != null && !title.isBlank();
        streamSongLabel.setText(show ? "Now playing metadata: " + title : "");
        streamSongLabel.setVisible(show);
        streamSongLabel.setManaged(show);
    }

    private void updateLiveBadge(PlayerState state) {
        if (liveBadgePill == null) {
            return;
        }
        liveBadgePill.getStyleClass().removeAll("chip-coral", "chip-amber", "chip-blue");
        boolean reduce = context.getMotionSettings().isReduceMotion()
                || Motion.isReduceMotion()
                || !moduleVisible;
        if (state == PlayerState.PLAYING) {
            liveBadgePill.getStyleClass().add("chip-coral");
            liveDot.setFill(Color.web("#FF7A7A"));
            liveBadgeLabel.setText("LIVE");
            if (reduce) {
                livePulse.stop();
                liveDot.setOpacity(1.0);
            } else if (livePulse.getStatus() != Animation.Status.RUNNING) {
                livePulse.play();
            }
        } else if (state == PlayerState.BUFFERING || state == PlayerState.LOADING) {
            liveBadgePill.getStyleClass().add("chip-amber");
            liveDot.setFill(Color.web("#FFB86B"));
            liveBadgeLabel.setText("BUFFERING");
            livePulse.stop();
            liveDot.setOpacity(1.0);
        } else if (state == PlayerState.ERROR) {
            liveBadgePill.getStyleClass().add("chip-coral");
            liveDot.setFill(Color.web("#FF7A7A"));
            liveBadgeLabel.setText("OFFLINE");
            livePulse.stop();
            liveDot.setOpacity(1.0);
        } else {
            liveBadgePill.getStyleClass().add("chip-blue");
            liveDot.setFill(Color.web("#7CC4FF"));
            liveBadgeLabel.setText(state == PlayerState.PAUSED ? "PAUSED" : "IDLE");
            livePulse.stop();
            liveDot.setOpacity(0.85);
        }
    }

    private void updateArtworkForStation(Station station) {
        resetFallbackArt(station.name());
        if (station.favicon().isBlank()) {
            return;
        }
        Thread artThread = new Thread(() -> context.getArtworkCache()
                .loadThumbnail(station.favicon(), 140)
                .ifPresent(img -> Platform.runLater(() -> {
                    if (engine.getCurrentStation()
                            .map(cur -> cur.canonicalStreamKey().equals(station.canonicalStreamKey()))
                            .orElse(false)) {
                        artImageView.setImage(img);
                        artImageView.setVisible(true);
                        artFallbackIcon.setVisible(false);
                        activeAccentColor = ArtColorExtractor.extractAccent(img, station.name());
                    }
                })), "daypulse-station-logo");
        artThread.setDaemon(true);
        artThread.start();
    }

    private void resetFallbackArt(String seed) {
        if (artImageView != null) {
            artImageView.setImage(null);
            artImageView.setVisible(false);
            artFallbackIcon.setVisible(true);
        }
        activeAccentColor = context.resolveActiveThemeMode() == ThemeMode.DARK
                ? Color.web("#F472B6")
                : Color.web("#BE185D");
        Color[] pair = ArtColorExtractor.gradientPair(seed);
        artCard.setStyle("-fx-background-radius: 20px; -fx-background-color: linear-gradient(to bottom right, "
                + ArtColorExtractor.toCssRgba(pair[0], 0.92) + ", "
                + ArtColorExtractor.toCssRgba(pair[1], 0.92) + ");");
    }

    private void toggleFavoriteCurrent() {
        Station current = engine.getCurrentStation().orElse(null);
        if (current != null) {
            toggleFavoriteStation(current);
        }
    }

    private void toggleFavoriteStation(Station station) {
        try {
            boolean added = context.getStationVaultStore().toggleFavorite(station);
            syncFavoriteButton();
            refreshPresetsBar();
            refreshFavoritesAndHistory();
            onStatusMessage(added
                    ? "Saved '" + station.name() + "' to Favorites & Quick Presets"
                    : "Removed '" + station.name() + "' from Favorites");
        } catch (VaultException ex) {
            onStatusMessage(ex.getMessage());
        }
    }

    private void syncFavoriteButton() {
        if (favBtn == null) {
            return;
        }
        boolean isFav = engine.getCurrentStation()
                .map(s -> context.getStationVaultStore().isFavorite(s))
                .orElse(false);
        favBtn.setIcon(isFav ? SvgIcons.Icon.HEART_FILLED : SvgIcons.Icon.HEART, 16);
        favBtn.setActiveToggled(isFav);
    }

    private void refreshFavoritesAndHistory() {
        if (favoritesListView != null) {
            favoritesListView.setItems(FXCollections.observableArrayList(
                    context.getStationVaultStore().getFavorites()));
            if (moduleVisible) {
                Motion.staggerListViewOnFirstLoad(favoritesListView, firstStaggeredTabs, listKey(favoritesListView));
            }
        }
        if (historyListView != null) {
            historyListView.setItems(FXCollections.observableArrayList(
                    context.getStationVaultStore().getHistory()));
            if (moduleVisible) {
                Motion.staggerListViewOnFirstLoad(historyListView, firstStaggeredTabs, listKey(historyListView));
            }
        }
    }

    private String listKey(ListView<Station> lv) {
        if (lv == forYouListView) return "forYou";
        if (lv == bangladeshListView) return "bangladesh";
        if (lv == genresListView) return "genres";
        if (lv == countriesListView) return "countries";
        if (lv == languagesListView) return "languages";
        if (lv == searchListView) return "search";
        if (lv == favoritesListView) return "favorites";
        if (lv == historyListView) return "history";
        return String.valueOf(System.identityHashCode(lv));
    }

    private Node createSharedArtPreview(Station station) {
        Color[] pair = ArtColorExtractor.gradientPair(station.name());
        StackPane preview = new StackPane();
        preview.setMinSize(104, 104);
        preview.setPrefSize(104, 104);
        preview.setMaxSize(104, 104);
        preview.setStyle("-fx-background-radius: 18px; -fx-background-color: linear-gradient(to bottom right, "
                + ArtColorExtractor.toCssRgba(pair[0], 0.94) + ", "
                + ArtColorExtractor.toCssRgba(pair[1], 0.94) + ");");
        Image cached = !station.favicon().isBlank() ? logoCache.get(station.favicon()) : null;
        if (cached != null) {
            ImageView iv = new ImageView(cached);
            iv.setFitWidth(104);
            iv.setFitHeight(104);
            iv.setPreserveRatio(false);
            Rectangle clip = new Rectangle(104, 104);
            clip.setArcWidth(18);
            clip.setArcHeight(18);
            iv.setClip(clip);
            preview.getChildren().add(iv);
        } else {
            preview.getChildren().add(SvgIcons.sized(SvgIcons.Icon.RADIO, 28));
        }
        return preview;
    }

    private void refreshAllLocalStationLists() {
        refreshPresetsBar();
        if (favoritesListView != null) favoritesListView.refresh();
        if (historyListView != null) historyListView.refresh();
        if (forYouListView != null) forYouListView.refresh();
        if (bangladeshListView != null) bangladeshListView.refresh();
    }

    private void exportFavoritesM3u() {
        if (rootPane == null || rootPane.getScene() == null || rootPane.getScene().getWindow() == null) {
            return;
        }
        FileChooser fc = new FileChooser();
        fc.setTitle("Export Favorite Radio Stations (.m3u)");
        fc.setInitialFileName("daypulse-favorites.m3u");
        fc.getExtensionFilters().add(new FileChooser.ExtensionFilter("M3U Playlists", "*.m3u", "*.m3u8"));
        File out = fc.showSaveDialog(rootPane.getScene().getWindow());
        if (out != null) {
            try {
                M3uCodec.write(out.toPath(), "DayPulse Favorite Radio Stations",
                        context.getStationVaultStore().getFavorites());
                onStatusMessage("Exported favorites to " + out.getName());
            } catch (VaultException ex) {
                onStatusMessage(ex.getMessage());
            }
        }
    }

    private void importFavoritesM3u() {
        if (rootPane == null || rootPane.getScene() == null || rootPane.getScene().getWindow() == null) {
            return;
        }
        FileChooser fc = new FileChooser();
        fc.setTitle("Import Favorite Radio Stations (.m3u)");
        fc.getExtensionFilters().add(new FileChooser.ExtensionFilter("M3U Files", "*.m3u", "*.m3u8"));
        File in = fc.showOpenDialog(rootPane.getScene().getWindow());
        if (in != null) {
            try {
                List<Station> imported = M3uCodec.read(in.toPath());
                int added = context.getStationVaultStore().importFavorites(imported);
                refreshFavoritesAndHistory();
                refreshPresetsBar();
                onStatusMessage("Imported " + added + " new station(s) into Favorites");
            } catch (VaultException ex) {
                onStatusMessage(ex.getMessage());
            }
        }
    }

    private void attachPresetKeyboardHandler(StackPane node) {
        node.addEventFilter(KeyEvent.KEY_PRESSED, event -> {
            if (!moduleVisible || event.isControlDown() || event.isMetaDown() || event.isAltDown()) {
                return;
            }
            if (node.getScene() != null && node.getScene().getFocusOwner() instanceof TextInputControl) {
                return;
            }
            int slot = switch (event.getCode()) {
                case DIGIT1, NUMPAD1 -> 1;
                case DIGIT2, NUMPAD2 -> 2;
                case DIGIT3, NUMPAD3 -> 3;
                case DIGIT4, NUMPAD4 -> 4;
                case DIGIT5, NUMPAD5 -> 5;
                case DIGIT6, NUMPAD6 -> 6;
                default -> 0;
            };
            if (slot > 0 && !isOffline()) {
                context.getStationVaultStore().getPresetSlot(slot).ifPresent(engine::tune);
                event.consume();
            }
        });
    }

    private void refreshCityMoodBadge() {
        if (cityMoodBtn == null) {
            return;
        }
        Settings settings = context.getSettings();
        WeatherSnapshot snap = context.getLatestWeatherSnapshot();
        var cityNow = TimeUtil.nowInZone(context.getClock(), settings.city().zoneId()).toLocalTime();
        SkyState sky = SkyState.compute(snap, cityNow, context.getDemoOverrides());
        WeatherCondition cond = switch (context.getDemoOverrides().weatherCondition()) {
            case CLEAR -> WeatherCondition.CLEAR;
            case CLOUDY -> WeatherCondition.OVERCAST;
            case RAIN -> WeatherCondition.RAIN;
            case HEAVY_RAIN -> WeatherCondition.HEAVY_RAIN;
            case STORM -> WeatherCondition.THUNDERSTORM;
            case LIVE -> snap != null ? snap.currentCondition() : WeatherCondition.CLEAR;
        };
        latestCityMood = context.getMoodMapper().mapMood(cond, sky.phase());
        cityMoodBtn.setText(settings.city().name() + ": " + latestCityMood.displayLabel());
    }

    private void setupVisualizerLoop() {
        visualizerListener = (dt, nowNanos) -> {
            if (engine.getState() != PlayerState.PLAYING) {
                visualizerIdleAccum += dt;
                if (visualizerIdleAccum < 0.032) {
                    return;
                }
                visualizerClockSec += Math.min(FrameClock.MAX_DT_SECONDS, visualizerIdleAccum);
                visualizerIdleAccum = 0.0;
            } else {
                visualizerIdleAccum = 0.0;
                visualizerClockSec += dt;
            }
            drawVisualizerFrame();
        };
    }

    private void syncVisualizerLoopState() {
        if (visualizerListener == null) {
            return;
        }
        if (moduleVisible && !context.getMotionSettings().isReduceMotion() && !Motion.isReduceMotion()) {
            FrameClock.getInstance().register(visualizerListener);
        } else {
            FrameClock.getInstance().unregister(visualizerListener);
            if (moduleVisible) {
                drawVisualizerFrame();
            }
        }
    }

    private void drawVisualizerFrame() {
        double w = visualizerCanvas.getWidth();
        double h = visualizerCanvas.getHeight();
        if (w <= 0 || h <= 0) {
            return;
        }
        GraphicsContext gc = visualizerCanvas.getGraphicsContext2D();
        gc.clearRect(0, 0, w, h);

        Visualizer vis = visualizers.get(activeVisualizerIndex);
        boolean playing = engine.getState() == PlayerState.PLAYING;
        ThemeMode theme = context.resolveActiveThemeMode();
        vis.render(gc, w, h, latestSpectrum, playing, visualizerClockSec,
                context.getMotionSettings().isReduceMotion(), theme, activeAccentColor);
    }

    private void updateGenreChipStyles() {
        for (Button btn : genreButtons) {
            boolean active = btn.getText().equalsIgnoreCase(selectedGenre);
            btn.getStyleClass().remove("chip-rose");
            if (active) {
                btn.getStyleClass().add("chip-rose");
                btn.setStyle("-fx-background-color: -dp-rose-soft; -fx-border-color: -dp-accent-rose; -fx-text-fill: -dp-accent-rose;");
            } else {
                btn.setStyle("");
            }
        }
    }

    private void syncEqSlidersFromEngine() {
        updatingEqUi = true;
        try {
            double[] gains = engine.getEqualizer().getBandGains();
            for (int i = 0; i < Math.min(eqSliders.size(), gains.length); i++) {
                eqSliders.get(i).setValue(gains[i]);
            }
        } finally {
            updatingEqUi = false;
        }
    }

    private void applySleepSelection() {
        String val = sleepCombo.getValue();
        if (val == null || val.endsWith("Off")) engine.startSleepTimer(0);
        else if (val.contains("15m")) engine.startSleepTimer(15);
        else if (val.contains("30m")) engine.startSleepTimer(30);
        else if (val.contains("45m")) engine.startSleepTimer(45);
        else if (val.contains("60m")) engine.startSleepTimer(60);
    }

    private void cancelBackgroundTasks() {
        if (activeDirectoryTask != null) {
            activeDirectoryTask.cancel(true);
        }
        if (activeMoodTask != null) {
            activeMoodTask.cancel(true);
        }
    }

    private boolean isOffline() {
        return context.getHttpGateway().isSimulatedOffline();
    }

    private static String formatSeconds(long totalSecs) {
        long s = Math.max(0L, totalSecs);
        long mins = s / 60L;
        long rem = s % 60L;
        return mins + ":" + (rem < 10 ? "0" : "") + rem;
    }

    private static String truncate(String s, int max) {
        if (s == null) return "";
        return s.length() <= max ? s : s.substring(0, Math.max(1, max - 1)) + "…";
    }

    private final class StationCell extends ListCell<Station> {
        private final HBox row = new HBox(10);
        private final StackPane badge = new StackPane();
        private final ImageView logo = new ImageView();
        private final Label initialLbl = new Label();
        private final Label nameLbl = new Label();
        private final Label metaLbl = new Label();
        private final Label tagsLbl = new Label();
        private final IconButton heartBtn = new IconButton(SvgIcons.Icon.HEART, "Toggle favorite station");
        private String boundFavicon = "";

        StationCell() {
            row.setAlignment(Pos.CENTER_LEFT);
            row.setPadding(new Insets(4, 4, 4, 4));

            badge.setMinSize(38, 38);
            badge.setMaxSize(38, 38);
            logo.setFitWidth(38);
            logo.setFitHeight(38);
            logo.setPreserveRatio(false);
            Rectangle clip = new Rectangle(38, 38);
            clip.setArcWidth(10);
            clip.setArcHeight(10);
            logo.setClip(clip);
            initialLbl.getStyleClass().addAll("type-14");
            initialLbl.setStyle("-fx-font-weight: bold; -fx-text-fill: white;");
            badge.getChildren().addAll(initialLbl, logo);

            nameLbl.getStyleClass().add("type-14");
            nameLbl.setStyle("-fx-font-weight: bold;");
            metaLbl.getStyleClass().addAll("type-12", "text-muted");
            tagsLbl.getStyleClass().addAll("type-12", "text-subtle");

            VBox info = new VBox(2, nameLbl, metaLbl, tagsLbl);
            info.setMinWidth(0);
            HBox.setHgrow(info, Priority.ALWAYS);

            heartBtn.setMinWidth(Region.USE_PREF_SIZE);
            heartBtn.setOnAction(e -> {
                e.consume();
                if (getItem() != null) {
                    toggleFavoriteStation(getItem());
                }
            });

            row.setOnMousePressed(e -> {
                if (getItem() != null) {
                    pendingSharedSourceBadge = badge;
                    pendingSharedStationKey = getItem().canonicalStreamKey();
                }
            });
            row.getChildren().addAll(badge, info, heartBtn);
        }

        @Override
        protected void updateItem(Station item, boolean empty) {
            super.updateItem(item, empty);
            if (empty || item == null) {
                setGraphic(null);
                setText(null);
                boundFavicon = "";
                return;
            }
            boolean offline = isOffline();
            row.setOpacity(offline ? 0.58 : 1.0);
            nameLbl.setText(item.name());
            metaLbl.setText((offline ? "Offline · " : "") + item.subtitle());
            tagsLbl.setText(item.tags().isBlank() ? "Live Internet Radio" : truncate(item.tags(), 56));
            tagsLbl.setManaged(!item.tags().isBlank());
            tagsLbl.setVisible(!item.tags().isBlank());

            boolean isFav = context.getStationVaultStore().isFavorite(item);
            heartBtn.setIcon(isFav ? SvgIcons.Icon.HEART_FILLED : SvgIcons.Icon.HEART, 14);
            heartBtn.setActiveToggled(isFav);

            Color[] pair = ArtColorExtractor.gradientPair(item.name());
            badge.setStyle("-fx-background-radius: 10px; -fx-background-color: linear-gradient(to bottom right, "
                    + ArtColorExtractor.toCssRgba(pair[0], 0.9) + ", "
                    + ArtColorExtractor.toCssRgba(pair[1], 0.9) + ");");
            initialLbl.setText(item.name().substring(0, 1).toUpperCase(Locale.ROOT));

            String iconUrl = item.favicon();
            if (!iconUrl.equals(boundFavicon)) {
                boundFavicon = iconUrl;
                Image cached = !iconUrl.isBlank() ? logoCache.get(iconUrl) : null;
                if (cached != null) {
                    logo.setImage(cached);
                    logo.setVisible(true);
                    initialLbl.setVisible(false);
                } else {
                    logo.setImage(null);
                    logo.setVisible(false);
                    initialLbl.setVisible(true);
                    if (!iconUrl.isBlank() && !offline) {
                        Thread loader = new Thread(() -> context.getArtworkCache()
                                .loadThumbnail(iconUrl, 40)
                                .ifPresent(img -> {
                                    logoCache.put(iconUrl, img);
                                    Platform.runLater(() -> {
                                        if (getItem() != null && iconUrl.equals(getItem().favicon())) {
                                            logo.setImage(img);
                                            logo.setVisible(true);
                                            initialLbl.setVisible(false);
                                        }
                                    });
                                }), "daypulse-cell-logo");
                        loader.setDaemon(true);
                        loader.start();
                    }
                }
            }
            setGraphic(row);
        }
    }
}
