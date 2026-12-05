package com.daypulse.module;

import com.daypulse.app.AppContext;
import com.daypulse.core.DayPulseEvent;
import com.daypulse.core.DayPulseModule;
import com.daypulse.core.DigestSection;
import com.daypulse.core.Settings;
import com.daypulse.core.ThemeMode;
import com.daypulse.sound.EqPreset;
import com.daypulse.sound.Equalizer;
import com.daypulse.sound.PlayerEngine;
import com.daypulse.sound.PlayerState;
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
import javafx.scene.control.ProgressIndicator;
import javafx.scene.control.Slider;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.Tooltip;
import javafx.scene.input.ClipboardContent;
import javafx.scene.input.Dragboard;
import javafx.scene.input.TransferMode;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.stage.DirectoryChooser;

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
    private Label trackTitleLabel;
    private Label trackArtistLabel;
    private Chip sourceChip;
    private Chip licenseChip;
    private ProgressIndicator bufferingSpinner;
    private Label statusMessageLabel;
    private Button retryBtn;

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

    private ListView<Track> queueListView;
    private ListView<Track> historyListView;
    private ListView<Track> libraryListView;
    private ListView<Track> radioListView;
    private TextField libraryFilterField;
    private TextField radioSearchField;
    private ComboBox<String> radioCountryCombo;
    private ComboBox<String> radioTagCombo;
    private Label radioStatusLabel;

    private List<Track> allLocalTracks = List.of();
    private Task<List<Track>> activeLibraryTask;
    private Task<List<Track>> activeRadioTask;

    public SoundPulseModule(AppContext context) {
        super(
                "soundpulse",
                "SoundPulse",
                "Local music, live radio, Creative Commons streams, EQ, and visualizer",
                "chip-rose");
        this.context = context;
        this.engine = context.getPlayerEngine();
        this.engine.addObserver(this);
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
        syncPlayerUi(engine.getState(), engine.getCurrentTrack().orElse(null));
        syncProgressUi(engine.getPositionMillis(), engine.getDurationMillis());
        refreshQueueViews();
        scanLocalLibraryAsync();
        return root;
    }

    @Override
    public void onShow() {
        if (visualizerTimer != null) {
            lastVisNanos = 0L;
            visualizerTimer.start();
        }
        if (radioListView != null && radioListView.getItems().isEmpty()) {
            searchRadioAsync();
        }
        refreshQueueViews();
    }

    @Override
    public void onHide() {
        if (visualizerTimer != null) {
            visualizerTimer.stop();
        }
        cancelBackgroundTasks();
    }

    @Override
    public DigestSection toDigestSection() {
        Optional<Track> cur = engine.getCurrentTrack();
        String trackLine = cur.map(t -> t.getTitle() + " — " + t.getArtist() + " (" + t.getSourceLabel() + ")")
                .orElse("No track loaded yet");
        String html = "<p>Current/Last track: <strong>" + HtmlEscape.escape(trackLine) + "</strong></p>"
                + "<p>Queue items: " + engine.getQueue().getItems().size() + "</p>";
        return new DigestSection("soundpulse", "SoundPulse", "#F472B6", html, trackLine, 5);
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

    private Card buildNowPlayingCard() {
        Card card = new Card(12);
        card.setPrefWidth(460);
        card.setMinWidth(410);

        // Visualizer switcher + EQ toggle
        HBox topBar = new HBox(8);
        topBar.setAlignment(Pos.CENTER_LEFT);
        Button visBtn = new Button("Visualizer: Bars");
        visBtn.getStyleClass().addAll("chip-btn", "type-12");
        visBtn.setOnAction(e -> {
            activeVisualizerIndex = (activeVisualizerIndex + 1) % visualizers.size();
            visBtn.setText("Visualizer: " + visualizers.get(activeVisualizerIndex).getName());
            drawVisualizerFrame();
        });

        Region topSpacer = new Region();
        HBox.setHgrow(topSpacer, Priority.ALWAYS);

        Button eqToggleBtn = new Button("10-Band EQ");
        eqToggleBtn.getStyleClass().addAll("chip-btn", "type-12");
        eqToggleBtn.setOnAction(e -> {
            boolean next = !eqPanel.isVisible();
            eqPanel.setVisible(next);
            eqPanel.setManaged(next);
        });
        topBar.getChildren().addAll(visBtn, topSpacer, eqToggleBtn);

        // Album art + visualizer stage
        artCard = new StackPane(Icons.soundBars());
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
        bufferingSpinner = new ProgressIndicator();
        bufferingSpinner.setMaxSize(18, 18);
        bufferingSpinner.setVisible(false);
        bufferingSpinner.setManaged(false);

        retryBtn = new Button("Retry");
        retryBtn.getStyleClass().addAll("chip-btn", "type-12");
        retryBtn.setVisible(false);
        retryBtn.setManaged(false);
        retryBtn.setOnAction(e -> engine.retryCurrent());

        HBox badgeRow = new HBox(8, sourceChip, licenseChip, bufferingSpinner, retryBtn);
        badgeRow.setAlignment(Pos.CENTER_LEFT);

        statusMessageLabel = new Label("");
        statusMessageLabel.getStyleClass().addAll("type-12", "text-muted");
        statusMessageLabel.setWrapText(true);
        statusMessageLabel.setVisible(false);
        statusMessageLabel.setManaged(false);

        // Seek bar
        seekSlider = new Slider(0, 100, 0);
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

        TabPane tabs = new TabPane();
        tabs.setTabClosingPolicy(TabPane.TabClosingPolicy.UNAVAILABLE);
        VBox.setVgrow(tabs, Priority.ALWAYS);

        tabs.getTabs().addAll(
                buildQueueTab(),
                buildLibraryTab(),
                buildRadioTab());
        card.getChildren().add(tabs);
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

        HBox actions = new HBox(8, playSelBtn, playNextBtn, queueSelBtn);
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

        HBox actions = new HBox(8, tuneBtn, queueRadioBtn);
        VBox content = new VBox(10, filters, radioStatusLabel, radioListView, actions);
        content.setPadding(new Insets(10, 0, 0, 0));
        return new Tab("Radio", content);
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
        Color accent = theme == ThemeMode.DARK ? Color.web("#F472B6") : Color.web("#BE185D");
        vis.render(gc, w, h, latestSpectrum, playing, visualizerClockSec,
                context.getMotionSettings().isReduceMotion(), theme, accent);
    }

    private void syncPlayerUi(PlayerState state, Track track) {
        if (trackTitleLabel == null) {
            return;
        }
        if (track == null) {
            trackTitleLabel.setText("Select a track or live radio station");
            trackArtistLabel.setText("Local Library · Radio Browser");
            sourceChip.setText("Idle");
            licenseChip.setText("No stream active");
            seekSlider.setDisable(true);
        } else {
            trackTitleLabel.setText(track.getTitle());
            trackArtistLabel.setText(track.getArtist());
            sourceChip.setText(track.getSourceLabel() + " · " + state.getLabel());
            licenseChip.setText(track.getLicenseLabel());
            seekSlider.setDisable(!track.isSeekable());
            int hash = Math.abs(track.getTitle().hashCode());
            String c1 = String.format("#%06X", 0x353555 | (hash & 0xBFBFBF));
            String c2 = String.format("#%06X", 0x252545 | ((hash >> 5) & 0xAFAFAF));
            artCard.setStyle("-fx-background-radius: 20px; -fx-background-color: linear-gradient(to bottom right, " + c1 + ", " + c2 + ");");
        }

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
