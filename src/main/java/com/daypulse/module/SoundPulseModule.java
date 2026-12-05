package com.daypulse.module;

import com.daypulse.app.AppContext;
import com.daypulse.core.DayPulseEvent;
import com.daypulse.core.DayPulseModule;
import com.daypulse.core.DigestSection;
import com.daypulse.core.Settings;
import com.daypulse.core.ThemeMode;
import com.daypulse.data.SecretsStore;
import com.daypulse.sound.ArtColorExtractor;
import com.daypulse.sound.EqPreset;
import com.daypulse.sound.Equalizer;
import com.daypulse.sound.JamendoSource;
import com.daypulse.sound.M3uCodec;
import com.daypulse.sound.MoodProfile;
import com.daypulse.sound.PlayerEngine;
import com.daypulse.sound.PlayerState;
import com.daypulse.sound.Playlist;
import com.daypulse.sound.RadioStationTrack;
import com.daypulse.sound.RepeatMode;
import com.daypulse.sound.Track;
import com.daypulse.ui.BarsVisualizer;
import com.daypulse.ui.Card;
import com.daypulse.ui.Chip;
import com.daypulse.ui.CircularVisualizer;
import com.daypulse.ui.Icons;
import com.daypulse.ui.MotionTokens;
import com.daypulse.ui.Visualizer;
import com.daypulse.ui.WaveVisualizer;
import com.daypulse.util.MissingClientIdException;
import com.daypulse.util.TimeUtil;
import com.daypulse.util.VaultException;
import com.daypulse.weather.SkyState;
import com.daypulse.weather.WeatherSnapshot;
import com.daypulse.web.HtmlEscape;
import javafx.animation.AnimationTimer;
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
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.MenuButton;
import javafx.scene.control.MenuItem;
import javafx.scene.control.ProgressIndicator;
import javafx.scene.control.Slider;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.control.TextField;
import javafx.scene.control.TextInputDialog;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.Tooltip;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.input.ClipboardContent;
import javafx.scene.input.Dragboard;
import javafx.scene.input.TransferMode;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.shape.Rectangle;
import javafx.stage.DirectoryChooser;
import javafx.stage.FileChooser;
import javafx.util.StringConverter;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * SoundPulse workspace: production audio player with Local Library, Radio Browser,
 * Up Next drag-reorder queue, 10-band AudioEqualizer, Sleep Timer, and 3-style Visualizer.
 */
public class SoundPulseModule extends DayPulseModule implements PlayerEngine.Observer {

    private static final Logger LOG = Logger.getLogger(SoundPulseModule.class.getName());

    private final AppContext context;
    private final PlayerEngine engine;
    private final List<Visualizer> visualizers = List.of(
            new BarsVisualizer(),
            new CircularVisualizer(),
            new WaveVisualizer());

    private int activeVisualizerIndex = 0;
    private final Canvas visualizerCanvas = new Canvas(340, 150);
    private AnimationTimer visualizerTimer;
    private float[] latestSpectrum = new float[64];
    private double visualizerClockSec = 0.0;
    private long lastVisNanos = 0L;

    private StackPane artCard;
    private ImageView artImageView;
    private Node artFallbackIcon;
    private Color activeAccentColor = Color.web("#F472B6");
    private String renderedArtTrackId = "";

    private Label trackTitleLabel;
    private Label trackArtistLabel;
    private Chip sourceChip;
    private Chip licenseChip;
    private Button favBtn;
    private MenuButton addToPlaylistMenuBtn;
    private ProgressIndicator bufferingSpinner;
    private Label statusMessageLabel;
    private Button retryBtn;
    private Button cityMoodBtn;
    private MoodProfile latestCityMood;
    private boolean moduleVisible = false;

    private Slider seekSlider;
    private Label elapsedLabel;
    private Label durationLabel;
    private boolean userSeeking = false;

    private Button playPauseBtn;
    private ToggleButton shuffleBtn;
    private Button repeatBtn;
    private ComboBox<String> sleepCombo;
    private Slider volumeSlider;
    private Button muteBtn;

    private VBox eqPanel;
    private CheckBox eqEnabledCheck;
    private ComboBox<EqPreset> eqPresetCombo;
    private final List<Slider> eqSliders = new ArrayList<>();
    private boolean updatingEqUi = false;

    private TabPane browserTabs;
    private Tab libraryTab;
    private Tab radioTab;
    private Tab jamendoTab;
    private Tab playlistsTab;
    private Tab favoritesTab;

    private ListView<Track> queueListView;
    private ListView<Track> historyListView;
    private ListView<Track> libraryListView;
    private ListView<Track> radioListView;
    private TextField libraryFilterField;
    private TextField radioSearchField;
    private ComboBox<String> radioCountryCombo;
    private ComboBox<String> radioTagCombo;
    private Label radioStatusLabel;

    private VBox jamendoSetupCard;
    private VBox jamendoBrowsePane;
    private TextField jamendoKeyQuickField;
    private TextField jamendoSearchField;
    private ComboBox<JamendoSource.JamendoSort> jamendoSortCombo;
    private String selectedJamendoTag = "chill";
    private final List<Button> jamendoMoodButtons = new ArrayList<>();
    private Label jamendoStatusLabel;
    private ListView<Track> jamendoListView;

    private ComboBox<Playlist> playlistCombo;
    private TextField playlistNameField;
    private Label playlistsStatusLabel;
    private ListView<Track> playlistTracksListView;
    private ListView<Track> favoritesListView;
    private Label favoritesStatusLabel;

    private List<Track> allLocalTracks = List.of();
    private Task<List<Track>> activeLibraryTask;
    private Task<List<Track>> activeRadioTask;
    private Task<List<Track>> activeJamendoTask;
    private Task<Void> activeMoodTask;

    public SoundPulseModule(AppContext context) {
        super(
                "soundpulse",
                "SoundPulse",
                "Local music, live radio, Creative Commons streams, EQ, and visualizer",
                "chip-rose");
        this.context = context;
        this.engine = context.getPlayerEngine();
        this.engine.addObserver(this);
        this.context.getEventBus().subscribe(DayPulseEvent.SettingsChanged.class,
                e -> Platform.runLater(() -> {
                    refreshJamendoMode();
                    refreshCityMoodBadge();
                    syncVisualizerLoopState();
                }));
        this.context.getEventBus().subscribe(DayPulseEvent.WeatherUpdated.class,
                e -> Platform.runLater(this::refreshCityMoodBadge));
        this.context.getEventBus().subscribe(DayPulseEvent.DemoOverridesChanged.class,
                e -> Platform.runLater(this::refreshCityMoodBadge));
        this.context.getEventBus().subscribe(DayPulseEvent.MoodSoundtrackRequested.class,
                e -> Platform.runLater(() -> playMood(e.mood())));
    }

    @Override
    public Node createIcon() {
        return Icons.soundBars();
    }

    @Override
    protected Node buildView() {
        HBox layout = new HBox(18, buildNowPlayingCard(), buildBrowserCard());
        layout.setAlignment(Pos.TOP_CENTER);
        layout.setMaxWidth(1080);
        layout.setPadding(new Insets(4, 0, 16, 0));

        StackPane root = new StackPane(layout);
        root.setAlignment(Pos.TOP_CENTER);

        setupVisualizerLoop();
        refreshJamendoMode();
        refreshPlaylistsUi(null);
        refreshFavoritesUi();
        syncPlayerUi(engine.getState(), engine.getCurrentTrack().orElse(null));
        syncProgressUi(engine.getPositionMillis(), engine.getDurationMillis());
        refreshQueueViews();
        refreshCityMoodBadge();
        scanLocalLibraryAsync();
        return root;
    }

    @Override
    public void onShow() {
        moduleVisible = true;
        syncVisualizerLoopState();
        if (radioListView != null && radioListView.getItems().isEmpty()) {
            searchRadioAsync();
        }
        refreshJamendoMode();
        refreshCityMoodBadge();
        refreshPlaylistsUi(null);
        refreshFavoritesUi();
        refreshQueueViews();
    }

    @Override
    public void onHide() {
        moduleVisible = false;
        if (visualizerTimer != null) {
            visualizerTimer.stop();
        }
        cancelBackgroundTasks();
    }

    private void syncVisualizerLoopState() {
        if (visualizerTimer == null) {
            return;
        }
        if (moduleVisible && !context.getMotionSettings().isReduceMotion()) {
            lastVisNanos = 0L;
            visualizerTimer.start();
        } else {
            visualizerTimer.stop();
            if (moduleVisible) {
                drawVisualizerFrame();
            }
        }
    }

    private void refreshCityMoodBadge() {
        if (cityMoodBtn == null) {
            return;
        }
        Settings settings = context.getSettings();
        WeatherSnapshot snap = context.getLatestWeatherSnapshot();
        var cityNow = TimeUtil.nowInZone(context.getClock(), settings.city().zoneId()).toLocalTime();
        SkyState sky = SkyState.compute(snap, cityNow, context.getDemoOverrides());
        var cond = switch (context.getDemoOverrides().weatherCondition()) {
            case CLEAR -> com.daypulse.weather.WeatherCondition.CLEAR;
            case CLOUDY -> com.daypulse.weather.WeatherCondition.OVERCAST;
            case RAIN -> com.daypulse.weather.WeatherCondition.RAIN;
            case HEAVY_RAIN -> com.daypulse.weather.WeatherCondition.HEAVY_RAIN;
            case STORM -> com.daypulse.weather.WeatherCondition.THUNDERSTORM;
            case LIVE -> snap != null ? snap.currentCondition() : com.daypulse.weather.WeatherCondition.CLEAR;
        };
        latestCityMood = context.getMoodMapper().mapMood(cond, sky.phase());
        cityMoodBtn.setText(settings.city().name() + ": " + latestCityMood.displayLabel());
        cityMoodBtn.setAccessibleText("Play " + latestCityMood.displayLabel()
                + " soundtrack for " + settings.city().name());
    }

    @Override
    public DigestSection toDigestSection() {
        Optional<Track> cur = engine.getCurrentTrack();
        long secs = context.getStreakTracker().getTodayRecord().listeningSeconds();
        long mins = secs / 60L;
        int favCount = context.getPlaylistStore().getFavorites().size();
        String trackLine = cur.map(t -> t.getTitle() + " — " + t.getArtist() + " (" + t.getSourceLabel() + ")")
                .orElse("No track loaded yet");
        String html = "<p>Current/Last track: <strong>" + HtmlEscape.escape(trackLine) + "</strong></p>"
                + "<p>Listening today: <strong>" + mins + " min</strong> (10 min daily streak goal) &middot; "
                + "Queue: " + engine.getQueue().getItems().size()
                + " &middot; Favorites: " + favCount + "</p>";
        String plain = trackLine + " · " + mins + "m listened today";
        return new DigestSection("soundpulse", "SoundPulse", "#F472B6", html, plain, 5);
    }

    @Override
    public void onStateChanged(PlayerState state, Track currentTrack) {
        Platform.runLater(() -> {
            syncPlayerUi(state, currentTrack);
            refreshQueueViews();
        });
    }

    @Override
    public void onProgress(long positionMillis, long durationMillis) {
        Platform.runLater(() -> syncProgressUi(positionMillis, durationMillis));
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
                statusMessageLabel.setText(message);
                statusMessageLabel.setVisible(message != null && !message.isBlank());
                statusMessageLabel.setManaged(message != null && !message.isBlank());
            }
        });
    }

    @Override
    public void onArtworkChanged(Track track, Object embeddedImage) {
        if (embeddedImage instanceof Image img) {
            Platform.runLater(() -> {
                if (engine.getCurrentTrack().map(cur -> cur.getId().equals(track.getId())).orElse(false)) {
                    renderedArtTrackId = track.getId();
                    applyLoadedArtwork(track, img);
                }
            });
        }
    }

    private Card buildNowPlayingCard() {
        Card card = new Card(12);
        card.setPrefWidth(460);
        card.setMinWidth(410);

        // Visualizer switcher + EQ toggle
        HBox topBar = new HBox(8);
        topBar.setAlignment(Pos.CENTER_LEFT);
        Button visBtn = new Button("Visualizer: Bars");
        visBtn.setAccessibleText("Switch audio visualizer style");
        visBtn.getStyleClass().addAll("chip-btn", "type-12");
        visBtn.setOnAction(e -> {
            activeVisualizerIndex = (activeVisualizerIndex + 1) % visualizers.size();
            visBtn.setText("Visualizer: " + visualizers.get(activeVisualizerIndex).getName());
            drawVisualizerFrame();
        });

        cityMoodBtn = new Button("Mood: Chill");
        cityMoodBtn.setAccessibleText("Play city weather mood soundtrack");
        cityMoodBtn.getStyleClass().addAll("chip-btn", "chip-amber", "type-12");
        cityMoodBtn.setTooltip(new Tooltip("Play soundtrack matched to active city weather & solar phase"));
        cityMoodBtn.setOnAction(e -> {
            if (latestCityMood != null) {
                playMood(latestCityMood);
            }
        });

        Region topSpacer = new Region();
        HBox.setHgrow(topSpacer, Priority.ALWAYS);

        Button eqToggleBtn = new Button("10-Band EQ");
        eqToggleBtn.setAccessibleText("Toggle 10-band graphic equalizer");
        eqToggleBtn.getStyleClass().addAll("chip-btn", "type-12");
        eqToggleBtn.setOnAction(e -> {
            boolean next = !eqPanel.isVisible();
            eqPanel.setVisible(next);
            eqPanel.setManaged(next);
        });
        topBar.getChildren().addAll(visBtn, cityMoodBtn, topSpacer, eqToggleBtn);

        // Album art + visualizer stage
        artFallbackIcon = Icons.soundBars();
        artImageView = new ImageView();
        artImageView.setFitWidth(130);
        artImageView.setFitHeight(130);
        artImageView.setPreserveRatio(false);
        artImageView.setVisible(false);
        Rectangle artClip = new Rectangle(130, 130);
        artClip.setArcWidth(20);
        artClip.setArcHeight(20);
        artImageView.setClip(artClip);

        artCard = new StackPane(artFallbackIcon, artImageView);
        artCard.setPrefSize(130, 130);
        artCard.setMaxSize(130, 130);
        artCard.setStyle("-fx-background-radius: 20px; -fx-background-color: linear-gradient(to bottom right, #F472B6, #A78BFA);");

        StackPane visPane = new StackPane(visualizerCanvas);
        visPane.setMinHeight(140);
        visPane.setPrefHeight(148);
        visualizerCanvas.widthProperty().bind(visPane.widthProperty());
        visualizerCanvas.heightProperty().bind(visPane.heightProperty());

        HBox stageRow = new HBox(16, artCard, visPane);
        stageRow.setAlignment(Pos.CENTER_LEFT);
        HBox.setHgrow(visPane, Priority.ALWAYS);

        // Track info
        trackTitleLabel = new Label("Select a track or live radio station");
        trackTitleLabel.getStyleClass().addAll("font-serif", "type-20");
        trackTitleLabel.setWrapText(true);

        trackArtistLabel = new Label("Local Library · Radio Browser");
        trackArtistLabel.getStyleClass().addAll("type-14", "text-muted");

        sourceChip = new Chip("Idle", "chip-rose", null);
        licenseChip = new Chip("Streaming / Local", "chip-blue", null);
        favBtn = new Button();
        favBtn.getStyleClass().add("icon-btn");
        favBtn.setAccessibleText("Favorite Track");
        favBtn.setGraphic(Icons.heartIcon(false));
        favBtn.setTooltip(new Tooltip("Toggle Favorite"));
        favBtn.setOnAction(e -> toggleFavoriteCurrentTrack());

        addToPlaylistMenuBtn = new MenuButton("+ Playlist");
        addToPlaylistMenuBtn.getStyleClass().addAll("chip-btn", "type-12");
        addToPlaylistMenuBtn.setOnShowing(e -> populatePlaylistMenu(
                addToPlaylistMenuBtn,
                engine.getCurrentTrack().orElse(null)));

        bufferingSpinner = new ProgressIndicator();
        bufferingSpinner.setMaxSize(18, 18);
        bufferingSpinner.setVisible(false);
        bufferingSpinner.setManaged(false);

        retryBtn = new Button("Retry");
        retryBtn.getStyleClass().addAll("chip-btn", "type-12");
        retryBtn.setVisible(false);
        retryBtn.setManaged(false);
        retryBtn.setOnAction(e -> engine.retryCurrent());

        HBox badgeRow = new HBox(8, sourceChip, licenseChip, favBtn, addToPlaylistMenuBtn, bufferingSpinner, retryBtn);
        badgeRow.setAlignment(Pos.CENTER_LEFT);

        statusMessageLabel = new Label("");
        statusMessageLabel.getStyleClass().addAll("type-12", "text-muted");
        statusMessageLabel.setWrapText(true);
        statusMessageLabel.setVisible(false);
        statusMessageLabel.setManaged(false);

        // Seek bar
        seekSlider = new Slider(0, 100, 0);
        seekSlider.setAccessibleText("Playback seek position");
        seekSlider.setOnMousePressed(e -> userSeeking = true);
        seekSlider.setOnMouseReleased(e -> {
            userSeeking = false;
            if (engine.getDurationMillis() > 0) {
                long target = Math.round((seekSlider.getValue() / 100.0) * engine.getDurationMillis());
                engine.seekMillis(target);
            }
        });
        elapsedLabel = new Label("0:00");
        elapsedLabel.getStyleClass().addAll("type-12", "text-muted");
        durationLabel = new Label("0:00");
        durationLabel.getStyleClass().addAll("type-12", "text-muted");
        Region timeSpacer = new Region();
        HBox.setHgrow(timeSpacer, Priority.ALWAYS);
        HBox timeRow = new HBox(8, elapsedLabel, timeSpacer, durationLabel);

        // Transport controls
        shuffleBtn = new ToggleButton("Shuffle");
        shuffleBtn.getStyleClass().addAll("chip-btn", "type-12");
        shuffleBtn.setSelected(engine.getQueue().isShuffle());
        shuffleBtn.setOnAction(e -> engine.setShuffle(shuffleBtn.isSelected()));

        Button prevBtn = new Button();
        prevBtn.getStyleClass().add("icon-btn");
        prevBtn.setAccessibleText("Previous Track");
        prevBtn.setGraphic(Icons.prevIcon());
        prevBtn.setOnAction(e -> engine.previous());

        playPauseBtn = new Button();
        playPauseBtn.getStyleClass().add("dp-primary-btn");
        playPauseBtn.setAccessibleText("Play or Pause");
        playPauseBtn.setGraphic(Icons.playIcon());
        playPauseBtn.setOnAction(e -> engine.togglePlayPause());
        MotionTokens.installPressScale(playPauseBtn, () -> context.getMotionSettings().isReduceMotion());

        Button nextBtn = new Button();
        nextBtn.getStyleClass().add("icon-btn");
        nextBtn.setAccessibleText("Next Track");
        nextBtn.setGraphic(Icons.nextIcon());
        nextBtn.setOnAction(e -> engine.next());

        repeatBtn = new Button(engine.getQueue().getRepeatMode().getLabel());
        repeatBtn.getStyleClass().addAll("chip-btn", "type-12");
        repeatBtn.setOnAction(e -> {
            engine.cycleRepeatMode();
            repeatBtn.setText(engine.getQueue().getRepeatMode().getLabel());
        });

        HBox transportRow = new HBox(10, shuffleBtn, prevBtn, playPauseBtn, nextBtn, repeatBtn);
        transportRow.setAlignment(Pos.CENTER);

        // Volume + Sleep Timer
        muteBtn = new Button();
        muteBtn.getStyleClass().add("icon-btn");
        muteBtn.setAccessibleText("Mute");
        muteBtn.setGraphic(Icons.volumeIcon(engine.isMuted()));
        muteBtn.setOnAction(e -> {
            engine.toggleMute();
            muteBtn.setGraphic(Icons.volumeIcon(engine.isMuted()));
        });

        volumeSlider = new Slider(0, 1, engine.getVolume());
        volumeSlider.setAccessibleText("Master volume");
        volumeSlider.setPrefWidth(120);
        volumeSlider.valueProperty().addListener((o, ov, nv) -> engine.setVolume(nv.doubleValue()));

        sleepCombo = new ComboBox<>(FXCollections.observableArrayList(
                "Sleep: Off", "Sleep: 15m", "Sleep: 30m", "Sleep: 45m", "Sleep: 60m"));
        sleepCombo.getStyleClass().add("dp-combo");
        sleepCombo.setValue("Sleep: Off");
        sleepCombo.setOnAction(e -> applySleepSelection());

        Region volSpacer = new Region();
        HBox.setHgrow(volSpacer, Priority.ALWAYS);
        HBox bottomControls = new HBox(8, muteBtn, volumeSlider, volSpacer, sleepCombo);
        bottomControls.setAlignment(Pos.CENTER_LEFT);

        eqPanel = buildEqPanel();
        eqPanel.setVisible(false);
        eqPanel.setManaged(false);

        card.getChildren().addAll(
                topBar, stageRow, trackTitleLabel, trackArtistLabel, badgeRow, statusMessageLabel,
                seekSlider, timeRow, transportRow, bottomControls, eqPanel);
        return card;
    }

    private VBox buildEqPanel() {
        VBox box = new VBox(10);
        box.getStyleClass().add("glass-card-subtle");

        Equalizer eq = engine.getEqualizer();
        eqEnabledCheck = new CheckBox("EQ On");
        eqEnabledCheck.getStyleClass().add("dp-check");
        eqEnabledCheck.setSelected(eq.isEnabled());
        eqEnabledCheck.setOnAction(e -> engine.setEqualizerEnabled(eqEnabledCheck.isSelected()));

        eqPresetCombo = new ComboBox<>(FXCollections.observableArrayList(EqPreset.values()));
        eqPresetCombo.getStyleClass().add("dp-combo");
        eqPresetCombo.setValue(eq.getPreset());
        eqPresetCombo.setOnAction(e -> {
            if (updatingEqUi || eqPresetCombo.getValue() == null) {
                return;
            }
            engine.applyEqualizerPreset(eqPresetCombo.getValue());
            syncEqSlidersFromEngine();
        });

        HBox eqHead = new HBox(12, eqEnabledCheck, eqPresetCombo);
        eqHead.setAlignment(Pos.CENTER_LEFT);

        HBox bandsRow = new HBox(6);
        bandsRow.setAlignment(Pos.CENTER);
        eqSliders.clear();
        String[] labels = {"32", "64", "125", "250", "500", "1k", "2k", "4k", "8k", "16k"};
        double[] gains = eq.getBandGains();

        for (int i = 0; i < Equalizer.BAND_COUNT; i++) {
            final int bandIdx = i;
            Slider s = new Slider(Equalizer.MIN_GAIN_DB, Equalizer.MAX_GAIN_DB, gains[i]);
            s.setOrientation(Orientation.VERTICAL);
            s.setPrefHeight(86);
            s.valueProperty().addListener((o, ov, nv) -> {
                if (!updatingEqUi) {
                    engine.setEqualizerBand(bandIdx, nv.doubleValue());
                    updatingEqUi = true;
                    eqPresetCombo.setValue(EqPreset.CUSTOM);
                    updatingEqUi = false;
                }
            });
            eqSliders.add(s);
            Label freq = new Label(labels[i]);
            freq.getStyleClass().addAll("type-12", "text-muted");
            VBox col = new VBox(4, s, freq);
            col.setAlignment(Pos.CENTER);
            HBox.setHgrow(col, Priority.ALWAYS);
            bandsRow.getChildren().add(col);
        }

        box.getChildren().addAll(eqHead, bandsRow);
        return box;
    }

    private Card buildBrowserCard() {
        Card card = new Card(10);
        HBox.setHgrow(card, Priority.ALWAYS);
        card.setMaxWidth(Double.MAX_VALUE);

        browserTabs = new TabPane();
        browserTabs.setTabClosingPolicy(TabPane.TabClosingPolicy.UNAVAILABLE);
        VBox.setVgrow(browserTabs, Priority.ALWAYS);

        libraryTab = buildLibraryTab();
        radioTab = buildRadioTab();
        jamendoTab = buildJamendoTab();
        playlistsTab = buildPlaylistsTab();
        favoritesTab = buildFavoritesTab();

        browserTabs.getTabs().addAll(
                buildQueueTab(),
                libraryTab,
                radioTab,
                jamendoTab,
                playlistsTab,
                favoritesTab);
        card.getChildren().add(browserTabs);
        return card;
    }

    private Tab buildQueueTab() {
        queueListView = new ListView<>();
        queueListView.setPrefHeight(330);
        queueListView.setCellFactory(lv -> new QueueCell());

        Button upBtn = new Button("Move Up");
        upBtn.getStyleClass().addAll("dp-secondary-btn", "type-12");
        upBtn.setOnAction(e -> {
            int idx = queueListView.getSelectionModel().getSelectedIndex();
            if (idx > 0) {
                engine.moveQueueItem(idx, idx - 1);
                refreshQueueViews();
                queueListView.getSelectionModel().select(idx - 1);
            }
        });

        Button downBtn = new Button("Move Down");
        downBtn.getStyleClass().addAll("dp-secondary-btn", "type-12");
        downBtn.setOnAction(e -> {
            int idx = queueListView.getSelectionModel().getSelectedIndex();
            if (idx >= 0 && idx + 1 < queueListView.getItems().size()) {
                engine.moveQueueItem(idx, idx + 1);
                refreshQueueViews();
                queueListView.getSelectionModel().select(idx + 1);
            }
        });

        Button removeBtn = new Button("Remove");
        removeBtn.getStyleClass().addAll("dp-secondary-btn", "type-12");
        removeBtn.setOnAction(e -> {
            int idx = queueListView.getSelectionModel().getSelectedIndex();
            if (idx >= 0) {
                engine.removeQueueItem(idx);
                refreshQueueViews();
            }
        });

        Button clearBtn = new Button("Clear");
        clearBtn.getStyleClass().addAll("dp-secondary-btn", "type-12");
        clearBtn.setOnAction(e -> {
            engine.clearQueue();
            refreshQueueViews();
        });

        HBox actions = new HBox(8, upBtn, downBtn, removeBtn, clearBtn);

        Label histHeader = new Label("Recently Played");
        histHeader.getStyleClass().addAll("type-12", "text-muted");
        historyListView = new ListView<>();
        historyListView.setPrefHeight(120);
        historyListView.setCellFactory(lv -> simpleTrackCell());
        historyListView.setOnMouseClicked(e -> {
            if (e.getClickCount() == 2) {
                Track t = historyListView.getSelectionModel().getSelectedItem();
                if (t != null) {
                    engine.playTracks(List.of(t), 0);
                }
            }
        });

        VBox content = new VBox(10, queueListView, actions, histHeader, historyListView);
        content.setPadding(new Insets(10, 0, 0, 0));
        return new Tab("Up Next", content);
    }

    private Tab buildLibraryTab() {
        libraryFilterField = new TextField();
        libraryFilterField.setPromptText("Filter local tracks...");
        libraryFilterField.getStyleClass().add("dp-field");
        libraryFilterField.textProperty().addListener((o, ov, nv) -> applyLibraryFilter());

        Button addFolderBtn = new Button("Choose Folder");
        addFolderBtn.getStyleClass().addAll("dp-primary-btn", "type-12");
        addFolderBtn.setOnAction(e -> pickAndAddMusicFolder());

        Button rescanBtn = new Button("Rescan");
        rescanBtn.getStyleClass().addAll("dp-secondary-btn", "type-12");
        rescanBtn.setOnAction(e -> scanLocalLibraryAsync());

        HBox top = new HBox(8, libraryFilterField, addFolderBtn, rescanBtn);
        HBox.setHgrow(libraryFilterField, Priority.ALWAYS);

        libraryListView = new ListView<>();
        libraryListView.setPrefHeight(420);
        libraryListView.setCellFactory(lv -> simpleTrackCell());
        libraryListView.setPlaceholder(new Label("No local MP3/M4A/WAV files yet. Choose a music folder."));
        libraryListView.setOnMouseClicked(e -> {
            if (e.getClickCount() == 2) {
                int idx = libraryListView.getSelectionModel().getSelectedIndex();
                if (idx >= 0) {
                    engine.playTracks(List.copyOf(libraryListView.getItems()), idx);
                }
            }
        });

        Button playSelBtn = new Button("Play Selected");
        playSelBtn.getStyleClass().addAll("dp-primary-btn", "type-12");
        playSelBtn.setOnAction(e -> {
            int idx = libraryListView.getSelectionModel().getSelectedIndex();
            if (idx >= 0) {
                engine.playTracks(List.copyOf(libraryListView.getItems()), idx);
            }
        });

        Button queueSelBtn = new Button("Add to Queue");
        queueSelBtn.getStyleClass().addAll("dp-secondary-btn", "type-12");
        queueSelBtn.setOnAction(e -> {
            Track t = libraryListView.getSelectionModel().getSelectedItem();
            if (t != null) {
                engine.addToQueue(t);
                refreshQueueViews();
            }
        });

        Button playNextBtn = new Button("Play Next");
        playNextBtn.getStyleClass().addAll("dp-secondary-btn", "type-12");
        playNextBtn.setOnAction(e -> {
            Track t = libraryListView.getSelectionModel().getSelectedItem();
            if (t != null) {
                engine.playNextInQueue(t);
                refreshQueueViews();
            }
        });

        MenuButton libPlaylistBtn = new MenuButton("+ Playlist");
        libPlaylistBtn.getStyleClass().addAll("chip-btn", "type-12");
        libPlaylistBtn.setOnShowing(e -> populatePlaylistMenu(
                libPlaylistBtn,
                libraryListView.getSelectionModel().getSelectedItem()));

        HBox actions = new HBox(8, playSelBtn, playNextBtn, queueSelBtn, libPlaylistBtn);
        VBox content = new VBox(10, top, libraryListView, actions);
        content.setPadding(new Insets(10, 0, 0, 0));
        return new Tab("Library", content);
    }

    private Tab buildRadioTab() {
        radioSearchField = new TextField();
        radioSearchField.setPromptText("Search radio stations...");
        radioSearchField.getStyleClass().add("dp-field");
        radioSearchField.setOnAction(e -> searchRadioAsync());

        radioCountryCombo = new ComboBox<>(FXCollections.observableArrayList(
                "All Countries", "BD (Bangladesh)", "US", "GB", "DE", "JP"));
        radioCountryCombo.getStyleClass().add("dp-combo");
        radioCountryCombo.setValue("BD (Bangladesh)");
        radioCountryCombo.setOnAction(e -> searchRadioAsync());

        radioTagCombo = new ComboBox<>(FXCollections.observableArrayList(
                "All Tags", "lofi", "chill", "jazz", "ambient", "news", "pop", "bangla"));
        radioTagCombo.getStyleClass().add("dp-combo");
        radioTagCombo.setValue("All Tags");
        radioTagCombo.setOnAction(e -> searchRadioAsync());

        Button searchBtn = new Button("Find");
        searchBtn.getStyleClass().addAll("dp-primary-btn", "type-12");
        searchBtn.setOnAction(e -> searchRadioAsync());

        HBox filters = new HBox(8, radioSearchField, radioCountryCombo, radioTagCombo, searchBtn);
        HBox.setHgrow(radioSearchField, Priority.ALWAYS);

        radioStatusLabel = new Label("Radio Browser directory (streamed live, never downloaded)");
        radioStatusLabel.getStyleClass().addAll("type-12", "text-muted");

        radioListView = new ListView<>();
        radioListView.setPrefHeight(390);
        radioListView.setCellFactory(lv -> simpleTrackCell());
        radioListView.setPlaceholder(new Label("No stations loaded yet. Click Find to browse Radio Browser."));
        radioListView.setOnMouseClicked(e -> {
            if (e.getClickCount() == 2) {
                int idx = radioListView.getSelectionModel().getSelectedIndex();
                if (idx >= 0) {
                    engine.playTracks(List.copyOf(radioListView.getItems()), idx);
                }
            }
        });

        Button tuneBtn = new Button("Tune Station");
        tuneBtn.getStyleClass().addAll("dp-primary-btn", "type-12");
        tuneBtn.setOnAction(e -> {
            int idx = radioListView.getSelectionModel().getSelectedIndex();
            if (idx >= 0) {
                engine.playTracks(List.copyOf(radioListView.getItems()), idx);
            }
        });

        Button queueRadioBtn = new Button("Add to Queue");
        queueRadioBtn.getStyleClass().addAll("dp-secondary-btn", "type-12");
        queueRadioBtn.setOnAction(e -> {
            Track t = radioListView.getSelectionModel().getSelectedItem();
            if (t != null) {
                engine.addToQueue(t);
                refreshQueueViews();
            }
        });

        MenuButton radioPlaylistBtn = new MenuButton("+ Playlist");
        radioPlaylistBtn.getStyleClass().addAll("chip-btn", "type-12");
        radioPlaylistBtn.setOnShowing(e -> populatePlaylistMenu(
                radioPlaylistBtn,
                radioListView.getSelectionModel().getSelectedItem()));

        HBox actions = new HBox(8, tuneBtn, queueRadioBtn, radioPlaylistBtn);
        VBox content = new VBox(10, filters, radioStatusLabel, radioListView, actions);
        content.setPadding(new Insets(10, 0, 0, 0));
        return new Tab("Radio", content);
    }

    private Tab buildJamendoTab() {
        jamendoSetupCard = buildJamendoSetupCard();
        jamendoBrowsePane = buildJamendoBrowsePane();
        StackPane stack = new StackPane(jamendoBrowsePane, jamendoSetupCard);
        stack.setAlignment(Pos.TOP_LEFT);
        stack.setPadding(new Insets(10, 0, 0, 0));
        return new Tab("Jamendo", stack);
    }

    private VBox buildJamendoSetupCard() {
        VBox card = new VBox(12);
        card.getStyleClass().add("glass-card-subtle");
        card.setMaxWidth(Double.MAX_VALUE);

        Label title = new Label("Jamendo Creative Commons Music (Optional)");
        title.getStyleClass().addAll("font-serif", "type-20");

        Label intro = new Label(
                "Local library playback, live Radio Browser, playlists, favorites, M3U import/export, "
                        + "10-band EQ, and visualizer all work with zero API keys. "
                        + "Add a free Jamendo Read-Only Client ID only if you want on-demand CC tracks:");
        intro.getStyleClass().addAll("type-12", "text-muted");
        intro.setWrapText(true);

        Label steps = new Label(
                "Where your Jamendo Client ID goes:\n"
                        + "  1. Create a free non-commercial app at https://devportal.jamendo.com/\n"
                        + "  2. Paste your Client ID below (or in Settings -> Optional Jamendo Client ID)\n"
                        + "  3. Stored locally in ~/.daypulse/secrets.json  (\"jamendoClientId\")\n"
                        + "     or set environment variable DAYPULSE_JAMENDO_CLIENT_ID");
        steps.getStyleClass().addAll("type-12");
        steps.setWrapText(true);

        jamendoKeyQuickField = new TextField();
        jamendoKeyQuickField.setPromptText("Paste Jamendo Client ID (e.g. from devportal.jamendo.com)...");
        jamendoKeyQuickField.getStyleClass().add("dp-field");

        Label saveFeedback = new Label("");
        saveFeedback.getStyleClass().addAll("type-12", "text-muted");
        saveFeedback.setVisible(false);
        saveFeedback.setManaged(false);

        Button saveKeyBtn = new Button("Save Client ID");
        saveKeyBtn.getStyleClass().addAll("dp-primary-btn", "type-12");
        saveKeyBtn.setOnAction(e -> {
            String key = jamendoKeyQuickField.getText() == null ? "" : jamendoKeyQuickField.getText().trim();
            if (key.isEmpty()) {
                saveFeedback.setText("Enter a non-empty Client ID first.");
                saveFeedback.setVisible(true);
                saveFeedback.setManaged(true);
                return;
            }
            try {
                SecretsStore.SecretsData prev = context.getSecretsStore().load();
                context.getSecretsStore().save(new SecretsStore.SecretsData(key, prev.youtubeApiKey()));
                saveFeedback.setVisible(false);
                saveFeedback.setManaged(false);
                refreshJamendoMode();
                searchJamendoAsync();
            } catch (VaultException ex) {
                saveFeedback.setText("Could not save secrets.json: " + ex.getMessage());
                saveFeedback.setVisible(true);
                saveFeedback.setManaged(true);
            }
        });

        Button openSettingsBtn = new Button("Open Settings");
        openSettingsBtn.getStyleClass().addAll("dp-secondary-btn", "type-12");
        openSettingsBtn.setOnAction(e -> context.getEventBus()
                .publish(new DayPulseEvent.OpenSettingsRequested(context.getClock().instant())));

        Button useRadioBtn = new Button("Use Radio & Local Music Instead");
        useRadioBtn.getStyleClass().addAll("dp-secondary-btn", "type-12");
        useRadioBtn.setOnAction(e -> {
            if (browserTabs != null && radioTab != null) {
                browserTabs.getSelectionModel().select(radioTab);
            }
        });

        HBox keyRow = new HBox(8, jamendoKeyQuickField, saveKeyBtn);
        HBox.setHgrow(jamendoKeyQuickField, Priority.ALWAYS);
        HBox secondaryRow = new HBox(8, openSettingsBtn, useRadioBtn);

        card.getChildren().addAll(title, intro, steps, keyRow, saveFeedback, secondaryRow);
        return card;
    }

    private VBox buildJamendoBrowsePane() {
        jamendoSearchField = new TextField();
        jamendoSearchField.setPromptText("Search Creative Commons tracks or artists...");
        jamendoSearchField.getStyleClass().add("dp-field");
        jamendoSearchField.setOnAction(e -> searchJamendoAsync());

        jamendoSortCombo = new ComboBox<>(FXCollections.observableArrayList(JamendoSource.JamendoSort.values()));
        jamendoSortCombo.getStyleClass().add("dp-combo");
        jamendoSortCombo.setValue(JamendoSource.JamendoSort.POPULAR);
        jamendoSortCombo.setOnAction(e -> searchJamendoAsync());

        Button searchBtn = new Button("Find");
        searchBtn.getStyleClass().addAll("dp-primary-btn", "type-12");
        searchBtn.setOnAction(e -> searchJamendoAsync());

        Button keyBtn = new Button("API Key");
        keyBtn.getStyleClass().addAll("dp-secondary-btn", "type-12");
        keyBtn.setOnAction(e -> context.getEventBus()
                .publish(new DayPulseEvent.OpenSettingsRequested(context.getClock().instant())));

        HBox top = new HBox(8, jamendoSearchField, jamendoSortCombo, searchBtn, keyBtn);
        HBox.setHgrow(jamendoSearchField, Priority.ALWAYS);

        FlowPane moodTagsPane = new FlowPane(6, 6);
        List<String> moods = List.of("Focus", "Chill", "Energetic", "Rainy day", "Acoustic", "Electronic", "Ambient");
        jamendoMoodButtons.clear();
        for (String tag : moods) {
            Button chipBtn = new Button(tag);
            chipBtn.getStyleClass().addAll("chip-btn", "type-12");
            chipBtn.setOnAction(e -> {
                String lower = tag.toLowerCase(Locale.ROOT);
                selectedJamendoTag = lower.equals(selectedJamendoTag) ? "" : lower;
                updateMoodChipStyles();
                searchJamendoAsync();
            });
            jamendoMoodButtons.add(chipBtn);
            moodTagsPane.getChildren().add(chipBtn);
        }
        updateMoodChipStyles();

        jamendoStatusLabel = new Label("Creative Commons streaming via Jamendo API v3.0 (never cached to audio disk)");
        jamendoStatusLabel.getStyleClass().addAll("type-12", "text-muted");

        jamendoListView = new ListView<>();
        jamendoListView.setPrefHeight(330);
        jamendoListView.setCellFactory(lv -> jamendoTrackCell());
        jamendoListView.setPlaceholder(new Label("Pick a mood tag or search above to discover Creative Commons tracks."));
        jamendoListView.setOnMouseClicked(e -> {
            if (e.getClickCount() == 2) {
                int idx = jamendoListView.getSelectionModel().getSelectedIndex();
                if (idx >= 0) {
                    engine.playTracks(List.copyOf(jamendoListView.getItems()), idx);
                }
            }
        });

        Button playBtn = new Button("Play Selected");
        playBtn.getStyleClass().addAll("dp-primary-btn", "type-12");
        playBtn.setOnAction(e -> {
            int idx = jamendoListView.getSelectionModel().getSelectedIndex();
            if (idx >= 0) {
                engine.playTracks(List.copyOf(jamendoListView.getItems()), idx);
            }
        });

        Button nextBtn = new Button("Play Next");
        nextBtn.getStyleClass().addAll("dp-secondary-btn", "type-12");
        nextBtn.setOnAction(e -> {
            Track t = jamendoListView.getSelectionModel().getSelectedItem();
            if (t != null) {
                engine.playNextInQueue(t);
                refreshQueueViews();
            }
        });

        Button queueBtn = new Button("Add to Queue");
        queueBtn.getStyleClass().addAll("dp-secondary-btn", "type-12");
        queueBtn.setOnAction(e -> {
            Track t = jamendoListView.getSelectionModel().getSelectedItem();
            if (t != null) {
                engine.addToQueue(t);
                refreshQueueViews();
            }
        });

        MenuButton addPlBtn = new MenuButton("+ Playlist");
        addPlBtn.getStyleClass().addAll("chip-btn", "type-12");
        addPlBtn.setOnShowing(e -> populatePlaylistMenu(
                addPlBtn,
                jamendoListView.getSelectionModel().getSelectedItem()));

        HBox actions = new HBox(8, playBtn, nextBtn, queueBtn, addPlBtn);

        VBox box = new VBox(10, top, moodTagsPane, jamendoStatusLabel, jamendoListView, actions);
        box.setVisible(false);
        box.setManaged(false);
        return box;
    }

    private Tab buildPlaylistsTab() {
        playlistCombo = new ComboBox<>();
        playlistCombo.getStyleClass().add("dp-combo");
        playlistCombo.setPrefWidth(210);
        playlistCombo.setConverter(new StringConverter<>() {
            @Override
            public String toString(Playlist p) {
                if (p == null) {
                    return "No playlist";
                }
                int count = p.entries() == null ? 0 : p.entries().size();
                return p.name() + " (" + count + ")";
            }

            @Override
            public Playlist fromString(String s) {
                return null;
            }
        });
        playlistCombo.setOnAction(e -> loadSelectedPlaylistTracks());

        playlistNameField = new TextField();
        playlistNameField.setPromptText("Playlist name...");
        playlistNameField.getStyleClass().add("dp-field");

        Button createBtn = new Button("New");
        createBtn.getStyleClass().addAll("dp-primary-btn", "type-12");
        createBtn.setOnAction(e -> createPlaylistFromField());

        Button renameBtn = new Button("Rename");
        renameBtn.getStyleClass().addAll("dp-secondary-btn", "type-12");
        renameBtn.setOnAction(e -> renameSelectedPlaylist());

        Button deleteBtn = new Button("Delete");
        deleteBtn.getStyleClass().addAll("dp-secondary-btn", "type-12");
        deleteBtn.setOnAction(e -> deleteSelectedPlaylist());

        HBox manageRow = new HBox(8, playlistCombo, playlistNameField, createBtn, renameBtn, deleteBtn);
        HBox.setHgrow(playlistNameField, Priority.ALWAYS);
        manageRow.setAlignment(Pos.CENTER_LEFT);

        playlistsStatusLabel = new Label("Create local playlists or import/export standard .m3u files.");
        playlistsStatusLabel.getStyleClass().addAll("type-12", "text-muted");

        playlistTracksListView = new ListView<>();
        playlistTracksListView.setPrefHeight(340);
        playlistTracksListView.setCellFactory(lv -> simpleTrackCell());
        playlistTracksListView.setPlaceholder(new Label("Playlist is empty. Use '+ Playlist' on Now Playing or any tab."));
        playlistTracksListView.setOnMouseClicked(e -> {
            if (e.getClickCount() == 2) {
                int idx = playlistTracksListView.getSelectionModel().getSelectedIndex();
                if (idx >= 0) {
                    engine.playTracks(List.copyOf(playlistTracksListView.getItems()), idx);
                }
            }
        });

        Button playAllBtn = new Button("Play All");
        playAllBtn.getStyleClass().addAll("dp-primary-btn", "type-12");
        playAllBtn.setOnAction(e -> {
            if (!playlistTracksListView.getItems().isEmpty()) {
                int idx = Math.max(0, playlistTracksListView.getSelectionModel().getSelectedIndex());
                engine.playTracks(List.copyOf(playlistTracksListView.getItems()), idx);
            }
        });

        Button removeTrackBtn = new Button("Remove Track");
        removeTrackBtn.getStyleClass().addAll("dp-secondary-btn", "type-12");
        removeTrackBtn.setOnAction(e -> removeSelectedTrackFromPlaylist());

        Button importM3uBtn = new Button("Import .m3u");
        importM3uBtn.getStyleClass().addAll("dp-secondary-btn", "type-12");
        importM3uBtn.setOnAction(e -> importM3uFile());

        Button exportM3uBtn = new Button("Export .m3u");
        exportM3uBtn.getStyleClass().addAll("dp-secondary-btn", "type-12");
        exportM3uBtn.setOnAction(e -> exportPlaylistToM3u());

        HBox actions = new HBox(8, playAllBtn, removeTrackBtn, importM3uBtn, exportM3uBtn);
        VBox content = new VBox(10, manageRow, playlistsStatusLabel, playlistTracksListView, actions);
        content.setPadding(new Insets(10, 0, 0, 0));
        return new Tab("Playlists", content);
    }

    private Tab buildFavoritesTab() {
        favoritesStatusLabel = new Label("Hearted tracks stored locally in ~/.daypulse/favorites.json");
        favoritesStatusLabel.getStyleClass().addAll("type-12", "text-muted");

        favoritesListView = new ListView<>();
        favoritesListView.setPrefHeight(390);
        favoritesListView.setCellFactory(lv -> simpleTrackCell());
        favoritesListView.setPlaceholder(new Label("No favorite tracks yet. Click the Heart icon on Now Playing."));
        favoritesListView.setOnMouseClicked(e -> {
            if (e.getClickCount() == 2) {
                int idx = favoritesListView.getSelectionModel().getSelectedIndex();
                if (idx >= 0) {
                    engine.playTracks(List.copyOf(favoritesListView.getItems()), idx);
                }
            }
        });

        Button playFavsBtn = new Button("Play Favorites");
        playFavsBtn.getStyleClass().addAll("dp-primary-btn", "type-12");
        playFavsBtn.setOnAction(e -> {
            if (!favoritesListView.getItems().isEmpty()) {
                int idx = Math.max(0, favoritesListView.getSelectionModel().getSelectedIndex());
                engine.playTracks(List.copyOf(favoritesListView.getItems()), idx);
            }
        });

        Button queueFavBtn = new Button("Add to Queue");
        queueFavBtn.getStyleClass().addAll("dp-secondary-btn", "type-12");
        queueFavBtn.setOnAction(e -> {
            Track t = favoritesListView.getSelectionModel().getSelectedItem();
            if (t != null) {
                engine.addToQueue(t);
                refreshQueueViews();
            }
        });

        Button unfavBtn = new Button("Remove Favorite");
        unfavBtn.getStyleClass().addAll("dp-secondary-btn", "type-12");
        unfavBtn.setOnAction(e -> {
            Track t = favoritesListView.getSelectionModel().getSelectedItem();
            if (t != null) {
                try {
                    context.getPlaylistStore().toggleFavorite(t);
                    refreshFavoritesUi();
                    syncFavoriteButton();
                } catch (VaultException ex) {
                    favoritesStatusLabel.setText("Error: " + ex.getMessage());
                }
            }
        });

        Button exportFavsBtn = new Button("Export .m3u");
        exportFavsBtn.getStyleClass().addAll("dp-secondary-btn", "type-12");
        exportFavsBtn.setOnAction(e -> exportTrackListToM3u("DayPulse Favorites", favoritesListView.getItems(), favoritesStatusLabel));

        HBox actions = new HBox(8, playFavsBtn, queueFavBtn, unfavBtn, exportFavsBtn);
        VBox content = new VBox(10, favoritesStatusLabel, favoritesListView, actions);
        content.setPadding(new Insets(10, 0, 0, 0));
        return new Tab("Favorites", content);
    }

    private void pickAndAddMusicFolder() {
        if (libraryListView.getScene() == null || libraryListView.getScene().getWindow() == null) {
            return;
        }
        DirectoryChooser chooser = new DirectoryChooser();
        chooser.setTitle("Choose Local Music Folder");
        File dir = chooser.showDialog(libraryListView.getScene().getWindow());
        if (dir == null) {
            return;
        }
        Settings current = context.getSettings();
        List<String> updatedFolders = new ArrayList<>(current.musicFolders());
        String abs = dir.getAbsolutePath();
        if (!updatedFolders.contains(abs)) {
            updatedFolders.add(abs);
            Settings next = new Settings(
                    current.userName(), current.city(), current.temperatureUnit(),
                    current.timeFormat(), current.themePreference(), current.bedtime(),
                    current.caffeineHalfLifeHours(), current.textScalePercent(),
                    current.reduceMotion(), current.alertSoundEnabled(),
                    List.copyOf(updatedFolders), current.onboardingCompleted());
            context.updateSettings(next);
        }
        scanLocalLibraryAsync();
    }

    private void scanLocalLibraryAsync() {
        if (activeLibraryTask != null) {
            activeLibraryTask.cancel(true);
        }
        Task<List<Track>> task = new Task<>() {
            @Override
            protected List<Track> call() throws Exception {
                return context.getLocalLibrarySource().browse("", "", "");
            }
        };
        activeLibraryTask = task;
        task.setOnSucceeded(e -> {
            if (task == activeLibraryTask) {
                allLocalTracks = task.getValue();
                applyLibraryFilter();
            }
        });
        Thread t = new Thread(task, "daypulse-library-scan");
        t.setDaemon(true);
        t.start();
    }

    private void applyLibraryFilter() {
        if (libraryListView == null) {
            return;
        }
        String q = libraryFilterField != null ? libraryFilterField.getText().trim().toLowerCase(Locale.ROOT) : "";
        List<Track> filtered = q.isEmpty()
                ? allLocalTracks
                : allLocalTracks.stream()
                .filter(t -> t.getTitle().toLowerCase(Locale.ROOT).contains(q)
                        || t.getArtist().toLowerCase(Locale.ROOT).contains(q))
                .toList();
        libraryListView.setItems(FXCollections.observableArrayList(filtered));
    }

    private void searchRadioAsync() {
        if (activeRadioTask != null) {
            activeRadioTask.cancel(true);
        }
        String query = radioSearchField.getText();
        String countryRaw = radioCountryCombo.getValue();
        String country = (countryRaw == null || countryRaw.startsWith("All"))
                ? ""
                : countryRaw.substring(0, 2);
        String tagRaw = radioTagCombo.getValue();
        String tag = (tagRaw == null || tagRaw.startsWith("All")) ? "" : tagRaw;

        radioStatusLabel.setText("Loading playable Radio Browser stations...");
        Task<List<Track>> task = new Task<>() {
            @Override
            protected List<Track> call() throws Exception {
                return context.getRadioBrowserSource().browse(query, tag, country);
            }
        };
        activeRadioTask = task;
        task.setOnSucceeded(e -> {
            if (task == activeRadioTask) {
                List<Track> stations = task.getValue();
                radioListView.setItems(FXCollections.observableArrayList(stations));
                radioStatusLabel.setText("Found " + stations.size() + " playable station(s) via Radio Browser");
            }
        });
        task.setOnFailed(e -> {
            if (task == activeRadioTask) {
                Throwable ex = task.getException();
                LOG.log(Level.INFO, "Radio search failed", ex);
                radioStatusLabel.setText(ex != null && ex.getMessage() != null
                        ? ex.getMessage()
                        : "Radio directory unavailable offline.");
            }
        });
        Thread t = new Thread(task, "daypulse-radio-search");
        t.setDaemon(true);
        t.start();
    }

    private void setupVisualizerLoop() {
        visualizerTimer = new AnimationTimer() {
            @Override
            public void handle(long now) {
                double dt = lastVisNanos == 0L ? 0.016 : Math.min(0.05, (now - lastVisNanos) / 1_000_000_000.0);
                lastVisNanos = now;
                visualizerClockSec += dt;
                drawVisualizerFrame();
            }
        };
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
        Color accent = activeAccentColor != null
                ? activeAccentColor
                : (theme == ThemeMode.DARK ? Color.web("#F472B6") : Color.web("#BE185D"));
        vis.render(gc, w, h, latestSpectrum, playing, visualizerClockSec,
                context.getMotionSettings().isReduceMotion(), theme, accent);
    }

    private void syncPlayerUi(PlayerState state, Track track) {
        if (trackTitleLabel == null) {
            return;
        }
        if (track == null) {
            trackTitleLabel.setText("Select a track or live radio station");
            trackArtistLabel.setText("Local Library · Radio Browser · Jamendo CC");
            sourceChip.setText("Idle");
            licenseChip.setText("No stream active");
            seekSlider.setDisable(true);
            favBtn.setDisable(true);
            addToPlaylistMenuBtn.setDisable(true);
            renderedArtTrackId = "";
            if (artImageView != null) {
                artImageView.setImage(null);
                artImageView.setVisible(false);
                artFallbackIcon.setVisible(true);
            }
            activeAccentColor = context.resolveActiveThemeMode() == ThemeMode.DARK
                    ? Color.web("#F472B6")
                    : Color.web("#BE185D");
            artCard.setStyle("-fx-background-radius: 20px; -fx-background-color: linear-gradient(to bottom right, #F472B6, #A78BFA);");
        } else {
            trackTitleLabel.setText(track.getTitle());
            trackArtistLabel.setText(track.getArtist()
                    + (track.getAlbum().isBlank() ? "" : "  ·  " + track.getAlbum()));
            sourceChip.setText(track.getSourceLabel() + " · " + state.getLabel());
            licenseChip.setText(track.getLicenseLabel().isBlank() ? track.getSourceLabel() : track.getLicenseLabel());
            seekSlider.setDisable(!track.isSeekable());
            favBtn.setDisable(false);
            addToPlaylistMenuBtn.setDisable(false);
            if (!track.getId().equals(renderedArtTrackId)) {
                renderedArtTrackId = track.getId();
                updateArtworkForTrack(track);
            }
        }
        syncFavoriteButton();

        boolean active = state == PlayerState.PLAYING || state == PlayerState.BUFFERING || state == PlayerState.LOADING;
        playPauseBtn.setGraphic(active ? Icons.pauseIcon() : Icons.playIcon());

        boolean buffering = state == PlayerState.BUFFERING || state == PlayerState.LOADING;
        bufferingSpinner.setVisible(buffering);
        bufferingSpinner.setManaged(buffering);

        boolean hasErr = state == PlayerState.ERROR;
        retryBtn.setVisible(hasErr);
        retryBtn.setManaged(hasErr);

        muteBtn.setGraphic(Icons.volumeIcon(engine.isMuted()));
        shuffleBtn.setSelected(engine.getQueue().isShuffle());
        repeatBtn.setText(engine.getQueue().getRepeatMode().getLabel());
    }

    /**
     * Switches to the best available source (Jamendo CC if Client ID configured -> Radio Browser -> Local Library)
     * and plays music matching the supplied weather mood.
     */
    public void playMood(MoodProfile mood) {
        if (mood == null) {
            return;
        }
        if (activeMoodTask != null) {
            activeMoodTask.cancel(true);
        }
        String tag = mood.primaryTag();
        onStatusMessage("Finding " + mood.displayLabel() + " soundtrack (" + tag + ")...");

        Task<Void> task = new Task<>() {
            private List<Track> chosenTracks = List.of();
            private String sourceLabel = "";
            private Tab targetTab = null;

            @Override
            protected Void call() {
                if (context.getJamendoSource().hasClientId()) {
                    try {
                        List<Track> jamendo = context.getJamendoSource().search("", tag, JamendoSource.JamendoSort.POPULAR);
                        if (!jamendo.isEmpty()) {
                            chosenTracks = jamendo;
                            sourceLabel = "Jamendo CC (" + tag + ")";
                            targetTab = jamendoTab;
                            return null;
                        }
                    } catch (Exception ex) {
                        LOG.log(Level.FINE, "Jamendo mood fallback triggered: " + ex.getMessage(), ex);
                    }
                }
                try {
                    List<Track> radio = context.getRadioBrowserSource().browse("", tag, "");
                    if (!radio.isEmpty()) {
                        chosenTracks = radio;
                        sourceLabel = "Radio Browser (" + tag + ")";
                        targetTab = radioTab;
                        return null;
                    }
                } catch (Exception ex) {
                    LOG.log(Level.FINE, "Radio mood fallback triggered: " + ex.getMessage(), ex);
                }
                try {
                    List<Track> local = context.getLocalLibrarySource().browse("", "", "");
                    if (!local.isEmpty()) {
                        chosenTracks = local;
                        sourceLabel = "Local Library";
                        targetTab = libraryTab;
                    }
                } catch (Exception ex) {
                    LOG.log(Level.FINE, "Local mood fallback failed: " + ex.getMessage(), ex);
                }
                return null;
            }

            @Override
            protected void succeeded() {
                if (this != activeMoodTask) {
                    return;
                }
                if (chosenTracks.isEmpty()) {
                    onStatusMessage("No tracks found for " + mood.displayLabel()
                            + " offline — choose a local music folder or connect to Radio Browser.");
                    return;
                }
                if (browserTabs != null && targetTab != null) {
                    browserTabs.getSelectionModel().select(targetTab);
                }
                engine.playTracks(chosenTracks, 0);
                onStatusMessage("Playing " + mood.displayLabel() + " via " + sourceLabel);
            }
        };
        activeMoodTask = task;
        Thread t = new Thread(task, "daypulse-mood-play");
        t.setDaemon(true);
        t.start();
    }

    private void refreshJamendoMode() {
        if (jamendoSetupCard == null || jamendoBrowsePane == null) {
            return;
        }
        boolean configured = context.getJamendoSource().hasClientId();
        jamendoSetupCard.setVisible(!configured);
        jamendoSetupCard.setManaged(!configured);
        jamendoBrowsePane.setVisible(configured);
        jamendoBrowsePane.setManaged(configured);
        if (configured && jamendoListView != null && jamendoListView.getItems().isEmpty()) {
            searchJamendoAsync();
        }
    }

    private void updateMoodChipStyles() {
        for (Button btn : jamendoMoodButtons) {
            String tag = btn.getText().toLowerCase(Locale.ROOT);
            boolean active = tag.equals(selectedJamendoTag);
            btn.getStyleClass().remove("chip-rose");
            if (active) {
                btn.getStyleClass().add("chip-rose");
                btn.setStyle("-fx-background-color: -dp-rose-soft; -fx-border-color: -dp-accent-rose; -fx-text-fill: -dp-accent-rose;");
            } else {
                btn.setStyle("");
            }
        }
    }

    private void searchJamendoAsync() {
        if (!context.getJamendoSource().hasClientId()) {
            refreshJamendoMode();
            return;
        }
        if (activeJamendoTask != null) {
            activeJamendoTask.cancel(true);
        }
        String query = jamendoSearchField != null ? jamendoSearchField.getText() : "";
        JamendoSource.JamendoSort sort = jamendoSortCombo != null && jamendoSortCombo.getValue() != null
                ? jamendoSortCombo.getValue()
                : JamendoSource.JamendoSort.POPULAR;
        jamendoStatusLabel.setText("Searching Jamendo Creative Commons tracks...");
        Task<List<Track>> task = new Task<>() {
            @Override
            protected List<Track> call() throws Exception {
                return context.getJamendoSource().search(query, selectedJamendoTag, sort);
            }
        };
        activeJamendoTask = task;
        task.setOnSucceeded(e -> {
            if (task == activeJamendoTask) {
                List<Track> tracks = task.getValue();
                jamendoListView.setItems(FXCollections.observableArrayList(tracks));
                jamendoStatusLabel.setText("Loaded " + tracks.size() + " CC tracks from Jamendo (" + sort.getDisplayLabel() + ")");
            }
        });
        task.setOnFailed(e -> {
            if (task == activeJamendoTask) {
                Throwable ex = task.getException();
                if (ex instanceof MissingClientIdException) {
                    refreshJamendoMode();
                    return;
                }
                jamendoStatusLabel.setText(ex != null && ex.getMessage() != null
                        ? ex.getMessage()
                        : "Jamendo unavailable right now.");
            }
        });
        Thread t = new Thread(task, "daypulse-jamendo-search");
        t.setDaemon(true);
        t.start();
    }

    private void updateArtworkForTrack(Track track) {
        Object embedded = engine.getEmbeddedArtwork();
        if (embedded instanceof Image img) {
            applyLoadedArtwork(track, img);
            return;
        }
        applyFallbackArtworkVisuals(track);
        String artUri = track.getArtworkUri();
        if (artUri == null || artUri.isBlank()) {
            return;
        }
        Thread artThread = new Thread(() -> context.getArtworkCache().loadThumbnail(artUri, 260)
                .ifPresent(img -> Platform.runLater(() -> {
                    if (track.getId().equals(renderedArtTrackId)) {
                        applyLoadedArtwork(track, img);
                    }
                })), "daypulse-artwork-fetch");
        artThread.setDaemon(true);
        artThread.start();
    }

    private void applyLoadedArtwork(Track track, Image img) {
        if (img == null || img.isError()) {
            applyFallbackArtworkVisuals(track);
            return;
        }
        artImageView.setImage(img);
        artImageView.setVisible(true);
        artFallbackIcon.setVisible(false);
        Color accent = ArtColorExtractor.extractAccent(img, track.getTitle());
        this.activeAccentColor = accent;
        String glow = ArtColorExtractor.toCssRgba(accent, 0.48);
        String tint = ArtColorExtractor.toCssRgba(accent, 0.25);
        artCard.setStyle("-fx-background-radius: 20px; -fx-background-color: " + tint
                + "; -fx-effect: dropshadow(gaussian, " + glow + ", 26, 0.2, 0, 6);");
    }

    private void applyFallbackArtworkVisuals(Track track) {
        if (artImageView != null) {
            artImageView.setImage(null);
            artImageView.setVisible(false);
            artFallbackIcon.setVisible(true);
        }
        Color[] pair = ArtColorExtractor.gradientPair(track.getTitle());
        this.activeAccentColor = pair[0];
        String c1 = ArtColorExtractor.toCssRgba(pair[0], 0.92);
        String c2 = ArtColorExtractor.toCssRgba(pair[1], 0.88);
        String glow = ArtColorExtractor.toCssRgba(pair[0], 0.36);
        artCard.setStyle("-fx-background-radius: 20px; -fx-background-color: linear-gradient(to bottom right, "
                + c1 + ", " + c2 + "); -fx-effect: dropshadow(gaussian, " + glow + ", 20, 0.15, 0, 5);");
    }

    private void toggleFavoriteCurrentTrack() {
        Optional<Track> cur = engine.getCurrentTrack();
        if (cur.isEmpty()) {
            return;
        }
        try {
            boolean nowFav = context.getPlaylistStore().toggleFavorite(cur.get());
            syncFavoriteButton();
            refreshFavoritesUi();
            onStatusMessage(nowFav ? "Added to Favorites" : "Removed from Favorites");
        } catch (VaultException ex) {
            onStatusMessage("Could not update Favorites: " + ex.getMessage());
        }
    }

    private void syncFavoriteButton() {
        if (favBtn == null) {
            return;
        }
        boolean isFav = engine.getCurrentTrack()
                .map(t -> context.getPlaylistStore().isFavorite(t))
                .orElse(false);
        favBtn.setGraphic(Icons.heartIcon(isFav));
    }

    private void populatePlaylistMenu(MenuButton menu, Track track) {
        menu.getItems().clear();
        if (track == null) {
            MenuItem none = new MenuItem("Select or load a track first");
            none.setDisable(true);
            menu.getItems().add(none);
            return;
        }
        for (Playlist playlist : context.getPlaylistStore().listPlaylists()) {
            MenuItem item = new MenuItem(playlist.name());
            item.setOnAction(e -> {
                try {
                    context.getPlaylistStore().addTrack(playlist.id(), track);
                    refreshPlaylistsUi(playlist.id());
                    onStatusMessage("Added '" + track.getTitle() + "' to " + playlist.name());
                } catch (VaultException ex) {
                    onStatusMessage("Could not add to playlist: " + ex.getMessage());
                }
            });
            menu.getItems().add(item);
        }
        MenuItem createNew = new MenuItem("+ Create New Playlist...");
        createNew.setOnAction(e -> promptAndCreatePlaylistWithTrack(track));
        menu.getItems().add(createNew);
    }

    private void promptAndCreatePlaylistWithTrack(Track track) {
        TextInputDialog dialog = new TextInputDialog("My Mix");
        dialog.setTitle("New Playlist");
        dialog.setHeaderText("Create a playlist for '" + track.getTitle() + "'");
        dialog.setContentText("Playlist name:");
        dialog.showAndWait().ifPresent(name -> {
            if (!name.isBlank()) {
                try {
                    Playlist created = context.getPlaylistStore().createPlaylistWithTracks(name, List.of(track));
                    refreshPlaylistsUi(created.id());
                    onStatusMessage("Created playlist '" + created.name() + "'");
                } catch (VaultException ex) {
                    onStatusMessage("Could not create playlist: " + ex.getMessage());
                }
            }
        });
    }

    private void refreshPlaylistsUi(String selectId) {
        if (playlistCombo == null) {
            return;
        }
        String targetId = selectId;
        if (targetId == null && playlistCombo.getValue() != null) {
            targetId = playlistCombo.getValue().id();
        }
        List<Playlist> all = context.getPlaylistStore().listPlaylists();
        playlistCombo.setItems(FXCollections.observableArrayList(all));
        Playlist match = null;
        if (targetId != null) {
            for (Playlist p : all) {
                if (p.id().equals(targetId)) {
                    match = p;
                    break;
                }
            }
        }
        if (match == null && !all.isEmpty()) {
            match = all.get(0);
        }
        playlistCombo.setValue(match);
        loadSelectedPlaylistTracks();
    }

    private void loadSelectedPlaylistTracks() {
        if (playlistCombo == null || playlistTracksListView == null) {
            return;
        }
        Playlist sel = playlistCombo.getValue();
        if (sel == null) {
            playlistTracksListView.setItems(FXCollections.observableArrayList());
            return;
        }
        playlistTracksListView.setItems(FXCollections.observableArrayList(sel.toTracks()));
    }

    private void createPlaylistFromField() {
        String name = playlistNameField.getText();
        try {
            Playlist created = context.getPlaylistStore().createPlaylist(name);
            playlistNameField.clear();
            refreshPlaylistsUi(created.id());
            playlistsStatusLabel.setText("Created playlist '" + created.name() + "'");
        } catch (VaultException ex) {
            playlistsStatusLabel.setText("Failed creating playlist: " + ex.getMessage());
        }
    }

    private void renameSelectedPlaylist() {
        Playlist sel = playlistCombo.getValue();
        String nextName = playlistNameField.getText();
        if (sel == null || nextName == null || nextName.isBlank()) {
            playlistsStatusLabel.setText("Select a playlist and type a new name first.");
            return;
        }
        try {
            Playlist updated = context.getPlaylistStore().renamePlaylist(sel.id(), nextName);
            playlistNameField.clear();
            refreshPlaylistsUi(updated.id());
            playlistsStatusLabel.setText("Renamed playlist to '" + updated.name() + "'");
        } catch (VaultException ex) {
            playlistsStatusLabel.setText("Rename failed: " + ex.getMessage());
        }
    }

    private void deleteSelectedPlaylist() {
        Playlist sel = playlistCombo.getValue();
        if (sel == null) {
            return;
        }
        try {
            context.getPlaylistStore().deletePlaylist(sel.id());
            refreshPlaylistsUi(null);
            playlistsStatusLabel.setText("Deleted playlist '" + sel.name() + "'");
        } catch (VaultException ex) {
            playlistsStatusLabel.setText("Delete failed: " + ex.getMessage());
        }
    }

    private void removeSelectedTrackFromPlaylist() {
        Playlist sel = playlistCombo.getValue();
        int idx = playlistTracksListView.getSelectionModel().getSelectedIndex();
        if (sel == null || idx < 0) {
            return;
        }
        try {
            context.getPlaylistStore().removeTrackAt(sel.id(), idx);
            refreshPlaylistsUi(sel.id());
        } catch (VaultException ex) {
            playlistsStatusLabel.setText("Could not remove track: " + ex.getMessage());
        }
    }

    private void importM3uFile() {
        if (playlistTracksListView.getScene() == null || playlistTracksListView.getScene().getWindow() == null) {
            return;
        }
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Import M3U Playlist");
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("M3U Playlists", "*.m3u", "*.m3u8"));
        File file = chooser.showOpenDialog(playlistTracksListView.getScene().getWindow());
        if (file == null) {
            return;
        }
        try {
            List<Track> imported = M3uCodec.read(file.toPath());
            String baseName = file.getName().replaceFirst("\\.[^.]+$", "");
            Playlist created = context.getPlaylistStore().createPlaylistWithTracks(baseName, imported);
            refreshPlaylistsUi(created.id());
            playlistsStatusLabel.setText("Imported " + imported.size() + " track(s) from " + file.getName());
        } catch (VaultException ex) {
            playlistsStatusLabel.setText("Import failed: " + ex.getMessage());
        }
    }

    private void exportPlaylistToM3u() {
        Playlist sel = playlistCombo.getValue();
        if (sel == null) {
            playlistsStatusLabel.setText("Select a playlist to export.");
            return;
        }
        exportTrackListToM3u(sel.name(), sel.toTracks(), playlistsStatusLabel);
    }

    private void exportTrackListToM3u(String title, List<Track> tracks, Label targetStatusLabel) {
        if (playlistTracksListView.getScene() == null || playlistTracksListView.getScene().getWindow() == null) {
            return;
        }
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Export M3U Playlist");
        chooser.setInitialFileName(title.replaceAll("[^a-zA-Z0-9._-]+", "_") + ".m3u");
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("M3U Playlist", "*.m3u"));
        File file = chooser.showSaveDialog(playlistTracksListView.getScene().getWindow());
        if (file == null) {
            return;
        }
        try {
            M3uCodec.write(file.toPath(), title, tracks);
            targetStatusLabel.setText("Exported " + tracks.size() + " track(s) to " + file.getName());
        } catch (VaultException ex) {
            targetStatusLabel.setText("Export failed: " + ex.getMessage());
        }
    }

    private void refreshFavoritesUi() {
        if (favoritesListView != null) {
            favoritesListView.setItems(FXCollections.observableArrayList(context.getPlaylistStore().getFavorites()));
        }
    }

    private static ListCell<Track> jamendoTrackCell() {
        return new ListCell<>() {
            @Override
            protected void updateItem(Track item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) {
                    setText(null);
                } else {
                    String dur = item.getDurationMillis() > 0 ? " · " + formatDuration(item.getDurationMillis()) : "";
                    String lic = item.getLicenseLabel().isBlank() ? "" : " · " + item.getLicenseLabel();
                    setText(item.getTitle() + "  —  " + item.getArtist() + lic + dur);
                }
            }
        };
    }

    private void syncProgressUi(long posMs, long durMs) {
        if (seekSlider == null) {
            return;
        }
        Optional<Track> cur = engine.getCurrentTrack();
        if (cur.isPresent() && cur.get().isLiveStream()) {
            elapsedLabel.setText("LIVE");
            durationLabel.setText(cur.get() instanceof RadioStationTrack rt ? rt.getCodec() : "STREAM");
            if (!userSeeking) {
                seekSlider.setValue(0);
            }
            return;
        }
        elapsedLabel.setText(formatDuration(posMs));
        durationLabel.setText(durMs > 0 ? formatDuration(durMs) : "--:--");
        if (!userSeeking && durMs > 0) {
            seekSlider.setValue(Math.max(0.0, Math.min(100.0, (posMs * 100.0) / durMs)));
        }
    }

    private void refreshQueueViews() {
        if (queueListView != null) {
            queueListView.setItems(FXCollections.observableArrayList(engine.getQueue().getItems()));
            if (engine.getQueue().getCurrentIndex() >= 0) {
                queueListView.getSelectionModel().select(engine.getQueue().getCurrentIndex());
            }
        }
        if (historyListView != null) {
            historyListView.setItems(FXCollections.observableArrayList(engine.getQueue().getHistory()));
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
        if (val == null || val.endsWith("Off")) {
            engine.startSleepTimer(0);
        } else if (val.contains("15m")) {
            engine.startSleepTimer(15);
        } else if (val.contains("30m")) {
            engine.startSleepTimer(30);
        } else if (val.contains("45m")) {
            engine.startSleepTimer(45);
        } else if (val.contains("60m")) {
            engine.startSleepTimer(60);
        }
    }

    private void cancelBackgroundTasks() {
        if (activeLibraryTask != null) {
            activeLibraryTask.cancel(true);
        }
        if (activeRadioTask != null) {
            activeRadioTask.cancel(true);
        }
        if (activeJamendoTask != null) {
            activeJamendoTask.cancel(true);
        }
        if (activeMoodTask != null) {
            activeMoodTask.cancel(true);
        }
    }

    private static String formatDuration(long ms) {
        if (ms <= 0) {
            return "0:00";
        }
        long totalSec = ms / 1000L;
        long mins = totalSec / 60L;
        long secs = totalSec % 60L;
        return String.format("%d:%02d", mins, secs);
    }

    private static ListCell<Track> simpleTrackCell() {
        return new ListCell<>() {
            @Override
            protected void updateItem(Track item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) {
                    setText(null);
                } else {
                    setText(item.getTitle() + "  —  " + item.getArtist() + "  [" + item.getSourceLabel() + "]");
                }
            }
        };
    }

    private final class QueueCell extends ListCell<Track> {
        QueueCell() {
            setOnDragDetected(event -> {
                if (getItem() == null) {
                    return;
                }
                Dragboard db = startDragAndDrop(TransferMode.MOVE);
                ClipboardContent cc = new ClipboardContent();
                cc.putString(String.valueOf(getIndex()));
                db.setContent(cc);
                event.consume();
            });
            setOnDragOver(event -> {
                if (event.getGestureSource() != this && event.getDragboard().hasString()) {
                    event.acceptTransferModes(TransferMode.MOVE);
                }
                event.consume();
            });
            setOnDragDropped(event -> {
                Dragboard db = event.getDragboard();
                boolean success = false;
                if (db.hasString() && getItem() != null) {
                    int from = Integer.parseInt(db.getString());
                    int to = getIndex();
                    engine.moveQueueItem(from, to);
                    refreshQueueViews();
                    success = true;
                }
                event.setDropCompleted(success);
                event.consume();
            });
            setOnMouseClicked(event -> {
                if (event.getClickCount() == 2 && getItem() != null) {
                    engine.playTrackFromQueue(getIndex());
                }
            });
        }

        @Override
        protected void updateItem(Track item, boolean empty) {
            super.updateItem(item, empty);
            if (empty || item == null) {
                setText(null);
            } else {
                boolean current = getIndex() == engine.getQueue().getCurrentIndex();
                setText((current ? "▶  " : "") + item.getTitle() + " — " + item.getArtist());
            }
        }
    }
}
