package com.daypulse.module;

import com.daypulse.app.AppContext;
import com.daypulse.core.DayPulseEvent;
import com.daypulse.core.DayPulseModule;
import com.daypulse.core.DigestSection;
import com.daypulse.core.ThemeMode;
import com.daypulse.read.AnalysisAxis;
import com.daypulse.read.Article;
import com.daypulse.read.FeedSourceConfig;
import com.daypulse.read.HeadlineItem;
import com.daypulse.read.LanguageAnalyzer;
import com.daypulse.read.RsvpController;
import com.daypulse.read.WikipediaService;
import com.daypulse.ui.Card;
import com.daypulse.ui.Chip;
import com.daypulse.ui.FrameClock;
import com.daypulse.ui.Motion;
import com.daypulse.ui.MotionTokens;
import com.daypulse.ui.RadarChartCanvas;
import com.daypulse.ui.controls.AnimatedTabs;
import com.daypulse.ui.controls.ModernComboBox;
import com.daypulse.ui.controls.ModernSlider;
import com.daypulse.ui.controls.ProgressRing;
import com.daypulse.ui.controls.SegmentedControl;
import com.daypulse.ui.controls.SmoothScroll;
import com.daypulse.ui.controls.StateBanner;
import com.daypulse.ui.controls.SvgIcons;
import com.daypulse.util.TimeUtil;
import com.daypulse.web.HtmlEscape;
import javafx.application.Platform;
import javafx.collections.FXCollections;
import javafx.concurrent.Task;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.ProgressBar;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TextField;
import javafx.scene.image.ImageView;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.shape.Rectangle;
import javafx.scene.text.Font;
import javafx.scene.text.FontWeight;
import javafx.scene.text.Text;
import javafx.scene.text.TextFlow;
import javafx.util.StringConverter;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * VeriRead workspace: curated RSS headlines, clean article extraction without WebView HTML injection,
 * 5-axis writing-style "Language signals" radar with clickable phrase highlighting,
 * Wikipedia REST context cards, and an AnimationTimer-driven 200–600 WPM RSVP reader.
 */
public class VeriReadModule extends DayPulseModule {

    private record ReadLogEntry(String title, String url, int wordCount, Instant readAt) {
    }

    private final AppContext context;
    private final RadarChartCanvas radarCanvas = new RadarChartCanvas();
    private final RsvpController rsvpController = new RsvpController();
    private final List<ReadLogEntry> readLog = new ArrayList<>();

    private FrameClock.FrameListener rsvpListener;

    private ComboBox<FeedSourceConfig> feedSelector;
    private TextField urlField;
    private Label feedStatusLabel;
    private ProgressRing feedLoadingSpinner;
    private ListView<HeadlineItem> headlinesListView;

    private Label articleTitleLabel;
    private Label articleMetaLabel;
    private Label highlightBannerLabel;
    private Button clearHighlightBtn;
    private Button openExternalArticleBtn;
    private SegmentedControl<Integer> readerSizeSegment;
    private int readerFontSizePx = 14;
    private TextFlow articleTextFlow;

    private Label radarDisclaimerLabel;
    private VBox axisRowsBox;
    private Label axisDetailLabel;

    private VBox wikiCardsBox;
    private Label wikiStatusLabel;

    private Label rsvpPrefixLabel;
    private Label rsvpOrpLabel;
    private Label rsvpSuffixLabel;
    private Button rsvpPlayPauseBtn;
    private ModernSlider rsvpWpmSlider;
    private Label rsvpWpmLabel;
    private ModernSlider rsvpScrubSlider;
    private Label rsvpProgressLabel;
    private boolean rsvpScrubbing = false;

    private AnimatedTabs inspectorTabs;
    private final Set<String> firstStaggeredLists = new HashSet<>();
    private boolean signalsFirstStaggered;
    private boolean wikiFirstStaggered;

    private Article currentArticle;
    private LanguageAnalyzer.LanguageReport currentReport;
    private AnalysisAxis.AxisResult highlightedAxis;
    private Task<?> activeFeedTask;
    private Task<?> activeArticleTask;
    private Task<?> activeWikiTask;

    public VeriReadModule(AppContext context) {
        super(
                "veriread",
                "VeriRead",
                "Distraction-free articles, language signals, and RSVP reader",
                "chip-blue");
        this.context = context;
        this.context.getEventBus().subscribe(DayPulseEvent.SettingsChanged.class,
                e -> Platform.runLater(() -> {
                    renderArticleTextFlow();
                    renderLanguageSignals();
                    if (headlinesListView != null) {
                        headlinesListView.refresh();
                    }
                    syncRsvpUi();
                }));
    }

    @Override
    public Node createIcon() {
        return SvgIcons.sized(SvgIcons.Icon.BOOK_OPEN, 20);
    }

    @Override
    protected Node buildView() {
        VBox root = new VBox(12);
        root.setMaxWidth(1120);
        root.setPadding(new Insets(2, 0, 8, 0));

        HBox toolbar = buildToolbar();
        HBox split = new HBox(14, buildHeadlinesColumn(), buildReaderTabsCard());
        split.setAlignment(Pos.TOP_CENTER);
        VBox.setVgrow(split, Priority.ALWAYS);

        root.getChildren().addAll(toolbar, split);

        setupRsvpLoop();
        populateFeedSelector();
        loadBuiltInSampleArticle();
        return root;
    }

    @Override
    public void onShow() {
        if (headlinesListView != null && headlinesListView.getItems().isEmpty()) {
            loadSelectedFeedsAsync();
        }
    }

    @Override
    public void onHide() {
        rsvpController.pause();
        FrameClock.getInstance().unregister(rsvpListener);
        radarCanvas.stopAnimation();
        syncRsvpUi();
        cancelTasks();
    }

    @Override
    public DigestSection toDigestSection() {
        if (readLog.isEmpty()) {
            return new DigestSection(
                    "veriread",
                    "VeriRead",
                    "#60A5FA",
                    "<p>No remote articles opened yet today — browse headlines or paste any link.</p>",
                    "No articles opened yet today",
                    2);
        }
        ReadLogEntry latest = readLog.get(0);
        String age = TimeUtil.formatRelativeAge(latest.readAt(), context.getClock().instant());
        String plain = "Articles read: " + readLog.size() + " · Latest: " + latest.title()
                + " (" + latest.wordCount() + " words, " + age + ")";
        StringBuilder html = new StringBuilder();
        html.append("<p>Articles read this session: <strong>").append(readLog.size()).append("</strong></p><ul>");
        int limit = Math.min(3, readLog.size());
        for (int i = 0; i < limit; i++) {
            ReadLogEntry e = readLog.get(i);
            html.append("<li><strong>").append(HtmlEscape.escape(e.title())).append("</strong> (")
                    .append(e.wordCount()).append(" words · ")
                    .append(HtmlEscape.escape(TimeUtil.formatRelativeAge(e.readAt(), context.getClock().instant())))
                    .append(")</li>");
        }
        html.append("</ul>");
        return new DigestSection("veriread", "VeriRead", "#60A5FA", html.toString(), plain, 2);
    }

    private HBox buildToolbar() {
        feedSelector = new ModernComboBox<>();
        feedSelector.setPrefWidth(225);
        feedSelector.setMinWidth(190);
        feedSelector.setConverter(new StringConverter<>() {
            @Override
            public String toString(FeedSourceConfig item) {
                if (item == null) {
                    return "";
                }
                return item.region().isBlank() ? item.name() : item.name() + " · " + item.region();
            }

            @Override
            public FeedSourceConfig fromString(String s) {
                return null;
            }
        });
        feedSelector.setOnAction(e -> loadSelectedFeedsAsync());

        urlField = new TextField();
        urlField.setPromptText("Paste any news/blog article URL (opens cleanly without ads or scripts)...");
        urlField.getStyleClass().add("dp-field");
        urlField.setOnAction(e -> loadArticleFromUrlAsync(urlField.getText()));

        Button loadUrlBtn = new Button("Extract Article");
        loadUrlBtn.getStyleClass().addAll("dp-primary-btn", "type-12");
        loadUrlBtn.setMinWidth(Region.USE_PREF_SIZE);
        loadUrlBtn.setOnAction(e -> loadArticleFromUrlAsync(urlField.getText()));
        MotionTokens.installPressScale(loadUrlBtn, () -> context.getMotionSettings().isReduceMotion());

        Button refreshFeedsBtn = new Button("Refresh Feeds");
        refreshFeedsBtn.getStyleClass().addAll("dp-secondary-btn", "type-12");
        refreshFeedsBtn.setMinWidth(Region.USE_PREF_SIZE);
        refreshFeedsBtn.setOnAction(e -> loadSelectedFeedsAsync());

        HBox bar = new HBox(8, feedSelector, urlField, loadUrlBtn, refreshFeedsBtn);
        HBox.setHgrow(urlField, Priority.ALWAYS);
        bar.setAlignment(Pos.CENTER_LEFT);
        return bar;
    }

    private Card buildHeadlinesColumn() {
        Card card = new Card(10);
        card.setPrefWidth(365);
        card.setMinWidth(320);

        HBox head = new HBox(8);
        head.setAlignment(Pos.CENTER_LEFT);
        Label title = new Label("Headlines");
        title.getStyleClass().add("type-16");
        title.setMinWidth(Region.USE_PREF_SIZE);
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        Button sampleBtn = new Button("Offline Sample");
        sampleBtn.getStyleClass().addAll("chip-btn", "type-12");
        sampleBtn.setMinWidth(Region.USE_PREF_SIZE);
        sampleBtn.setOnAction(e -> loadBuiltInSampleArticle());
        head.getChildren().addAll(title, spacer, sampleBtn);

        feedStatusLabel = new Label("Curated RSS feeds (pure XML, never HTML scripts)");
        feedStatusLabel.getStyleClass().addAll("type-12", "text-muted");
        feedStatusLabel.setWrapText(true);
        feedStatusLabel.setMinHeight(Region.USE_PREF_SIZE);
        HBox.setHgrow(feedStatusLabel, Priority.ALWAYS);

        feedLoadingSpinner = new ProgressRing(18);
        feedLoadingSpinner.setStrokeWidth(2.2);
        feedLoadingSpinner.setAccentTone(ModernSlider.AccentTone.VIOLET);
        feedLoadingSpinner.setProgress(-1);
        feedLoadingSpinner.setVisible(false);
        feedLoadingSpinner.setManaged(false);
        feedLoadingSpinner.setAccessibleText("Loading feed or article");

        HBox feedStatusRow = new HBox(8, feedLoadingSpinner, feedStatusLabel);
        feedStatusRow.setAlignment(Pos.CENTER_LEFT);

        headlinesListView = new ListView<>();
        headlinesListView.setPrefHeight(335);
        headlinesListView.setMinHeight(210);
        headlinesListView.setPlaceholder(StateBanner.placeholder(
                "No headlines loaded. Click Offline Sample or Refresh Feeds."));
        SmoothScroll.attachListView(headlinesListView);
        VBox.setVgrow(headlinesListView, Priority.ALWAYS);
        headlinesListView.setCellFactory(lv -> new ListCell<>() {
            @Override
            protected void updateItem(HeadlineItem item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) {
                    setGraphic(null);
                    setText(null);
                } else {
                    Label titleLbl = new Label(item.title());
                    titleLbl.setWrapText(true);
                    titleLbl.setMinHeight(Region.USE_PREF_SIZE);
                    titleLbl.getStyleClass().add("type-14");
                    String age = TimeUtil.formatRelativeAge(item.publishedAt(), context.getClock().instant());
                    Chip sourceBadge = new Chip(item.sourceName() + " · " + age, "chip-blue", null);
                    sourceBadge.setMinWidth(Region.USE_PREF_SIZE);
                    sourceBadge.setMaxWidth(Region.USE_PREF_SIZE);
                    VBox cellBox = new VBox(5, titleLbl, sourceBadge);
                    cellBox.setPadding(new Insets(4, 2, 4, 2));
                    cellBox.prefWidthProperty().bind(lv.widthProperty().subtract(34));
                    setGraphic(cellBox);
                }
            }
        });
        headlinesListView.setOnMouseClicked(e -> {
            HeadlineItem selected = headlinesListView.getSelectionModel().getSelectedItem();
            if (selected != null && e.getClickCount() >= 1) {
                urlField.setText(selected.link());
                loadArticleFromUrlAsync(selected.link());
            }
        });

        card.getChildren().addAll(head, feedStatusRow, headlinesListView);
        return card;
    }

    private Card buildReaderTabsCard() {
        Card card = new Card(10);
        HBox.setHgrow(card, Priority.ALWAYS);
        card.setMaxWidth(Double.MAX_VALUE);

        inspectorTabs = new AnimatedTabs();
        inspectorTabs.setAccentTone(ModernSlider.AccentTone.VIOLET);
        VBox.setVgrow(inspectorTabs, Priority.ALWAYS);

        inspectorTabs.setTabs(List.of(
                buildReaderTab(),
                buildLanguageSignalsTab(),
                buildWikipediaTab(),
                buildRsvpTab()
        ));
        card.getChildren().add(inspectorTabs);
        return card;
    }

    private AnimatedTabs.TabSpec buildReaderTab() {
        articleTitleLabel = new Label("Select a headline or sample article");
        articleTitleLabel.getStyleClass().addAll("font-serif", "type-20");
        articleTitleLabel.setWrapText(true);
        articleTitleLabel.setMinHeight(Region.USE_PREF_SIZE);

        articleMetaLabel = new Label("");
        articleMetaLabel.getStyleClass().addAll("type-12", "text-muted");
        articleMetaLabel.setWrapText(true);
        articleMetaLabel.setMinHeight(Region.USE_PREF_SIZE);

        readerSizeSegment = new SegmentedControl<>(List.of(
                new SegmentedControl.Segment<>(13, "S"),
                new SegmentedControl.Segment<>(14, "M"),
                new SegmentedControl.Segment<>(16, "L"),
                new SegmentedControl.Segment<>(19, "XL")
        ));
        readerSizeSegment.setAccentTone(ModernSlider.AccentTone.VIOLET);
        readerSizeSegment.setSelectedValue(14);
        readerSizeSegment.selectedValueProperty().addListener((o, ov, nv) -> {
            if (nv != null) {
                readerFontSizePx = nv;
                renderArticleTextFlow();
            }
        });

        openExternalArticleBtn = new Button("Open Source in Browser");
        openExternalArticleBtn.setGraphic(SvgIcons.sized(SvgIcons.Icon.EXTERNAL_LINK, 13));
        openExternalArticleBtn.setGraphicTextGap(5);
        openExternalArticleBtn.getStyleClass().addAll("dp-secondary-btn", "type-12");
        openExternalArticleBtn.setMinWidth(Region.USE_PREF_SIZE);
        openExternalArticleBtn.setOnAction(e -> {
            if (currentArticle != null) {
                context.getEventBus().publish(new DayPulseEvent.OpenExternalUrlRequested(
                        context.getClock().instant(), currentArticle.url()));
            }
        });

        HBox metaBar = new HBox(10, articleMetaLabel, readerSizeSegment, openExternalArticleBtn);
        HBox.setHgrow(articleMetaLabel, Priority.ALWAYS);
        metaBar.setAlignment(Pos.CENTER_LEFT);

        highlightBannerLabel = new Label("");
        highlightBannerLabel.getStyleClass().add("type-12");
        clearHighlightBtn = new Button("Clear Highlight");
        clearHighlightBtn.getStyleClass().addAll("chip-btn", "type-12");
        clearHighlightBtn.setMinWidth(Region.USE_PREF_SIZE);
        clearHighlightBtn.setOnAction(e -> applyAxisHighlight(null));
        HBox highlightBar = new HBox(8, highlightBannerLabel, clearHighlightBtn);
        highlightBar.setAlignment(Pos.CENTER_LEFT);
        highlightBar.setVisible(false);
        highlightBar.setManaged(false);
        highlightBannerLabel.setUserData(highlightBar);

        articleTextFlow = new TextFlow();
        articleTextFlow.setLineSpacing(5.0);
        articleTextFlow.setPadding(new Insets(6, 10, 12, 4));

        ScrollPane scroller = new ScrollPane(articleTextFlow);
        scroller.setFitToWidth(true);
        SmoothScroll.attach(scroller);
        VBox.setVgrow(scroller, Priority.ALWAYS);

        VBox content = new VBox(10, articleTitleLabel, metaBar, highlightBar, scroller);
        content.setPadding(new Insets(10, 0, 0, 0));
        return new AnimatedTabs.TabSpec("reader", "Article Reader", content);
    }

    private AnimatedTabs.TabSpec buildLanguageSignalsTab() {
        Label heading = new Label(LanguageAnalyzer.PANEL_TITLE);
        heading.getStyleClass().addAll("font-serif", "type-20");

        radarDisclaimerLabel = new Label(LanguageAnalyzer.DISCLAIMER);
        radarDisclaimerLabel.getStyleClass().addAll("type-12", "text-muted");
        radarDisclaimerLabel.setWrapText(true);

        radarCanvas.setOnAxisSelected(axis -> selectSignalAxis(axis, false));

        axisRowsBox = new VBox(8);
        HBox.setHgrow(axisRowsBox, Priority.ALWAYS);

        HBox topRow = new HBox(14, radarCanvas, axisRowsBox);
        topRow.setAlignment(Pos.CENTER_LEFT);

        axisDetailLabel = new Label("Click any axis row or radar label to highlight matching writing-style phrases in the article.");
        axisDetailLabel.getStyleClass().add("glass-card-subtle");
        axisDetailLabel.setMaxWidth(Double.MAX_VALUE);
        axisDetailLabel.setWrapText(true);

        VBox content = new VBox(10, heading, radarDisclaimerLabel, topRow, axisDetailLabel);
        content.setPadding(new Insets(10, 0, 0, 0));
        return new AnimatedTabs.TabSpec("signals", LanguageAnalyzer.PANEL_TITLE, content);
    }

    private AnimatedTabs.TabSpec buildWikipediaTab() {
        wikiStatusLabel = new Label("Key entities extracted automatically for neutral background context.");
        wikiStatusLabel.getStyleClass().addAll("type-12", "text-muted");
        wikiStatusLabel.setWrapText(true);

        wikiCardsBox = new VBox(10);
        ScrollPane scroller = new ScrollPane(wikiCardsBox);
        scroller.setFitToWidth(true);
        SmoothScroll.attach(scroller);
        VBox.setVgrow(scroller, Priority.ALWAYS);

        Label attribution = new Label("Context summaries via Wikimedia REST API v1 (CC BY-SA 4.0 / GFDL). Links open in system browser.");
        attribution.getStyleClass().addAll("type-12", "text-muted");
        attribution.setWrapText(true);

        VBox content = new VBox(10, wikiStatusLabel, scroller, attribution);
        content.setPadding(new Insets(10, 0, 0, 0));
        return new AnimatedTabs.TabSpec("context", "Context Cards", content);
    }

    private AnimatedTabs.TabSpec buildRsvpTab() {
        Label intro = new Label("Optimal Recognition Point (ORP) RSVP Speed Reader — calibrated by AnimationTimer elapsed nanos.");
        intro.getStyleClass().addAll("type-12", "text-muted");
        intro.setWrapText(true);

        // Split ORP display so focus character stays horizontally anchored in the center
        rsvpPrefixLabel = new Label("");
        rsvpPrefixLabel.setMinWidth(180);
        rsvpPrefixLabel.setPrefWidth(180);
        rsvpPrefixLabel.setAlignment(Pos.CENTER_RIGHT);
        rsvpPrefixLabel.setFont(Font.font("Inter", FontWeight.SEMI_BOLD, 34));

        rsvpOrpLabel = new Label("•");
        rsvpOrpLabel.setFont(Font.font("Inter", FontWeight.BOLD, 36));
        rsvpOrpLabel.setStyle("-fx-text-fill: #F43F5E;");

        rsvpSuffixLabel = new Label(" ready");
        rsvpSuffixLabel.setMinWidth(180);
        rsvpSuffixLabel.setPrefWidth(180);
        rsvpSuffixLabel.setAlignment(Pos.CENTER_LEFT);
        rsvpSuffixLabel.setFont(Font.font("Inter", FontWeight.SEMI_BOLD, 34));

        HBox wordRow = new HBox(0, rsvpPrefixLabel, rsvpOrpLabel, rsvpSuffixLabel);
        wordRow.setAlignment(Pos.CENTER);

        Label centerTick = new Label("|");
        centerTick.setStyle("-fx-text-fill: rgba(244, 63, 94, 0.55); -fx-font-size: 13px;");
        Label bottomTick = new Label("|");
        bottomTick.setStyle("-fx-text-fill: rgba(244, 63, 94, 0.55); -fx-font-size: 13px;");

        VBox stage = new VBox(4, centerTick, wordRow, bottomTick);
        stage.getStyleClass().add("glass-card-subtle");
        stage.setAlignment(Pos.CENTER);
        stage.setMinHeight(175);

        rsvpPlayPauseBtn = new Button("Play");
        rsvpPlayPauseBtn.getStyleClass().addAll("dp-primary-btn", "type-14");
        rsvpPlayPauseBtn.setMinWidth(Region.USE_PREF_SIZE);
        rsvpPlayPauseBtn.setOnAction(e -> toggleRsvpPlayback());

        Button rewindBtn = new Button("Rewind -10 words");
        rewindBtn.getStyleClass().addAll("dp-secondary-btn", "type-12");
        rewindBtn.setMinWidth(Region.USE_PREF_SIZE);
        rewindBtn.setOnAction(e -> {
            rsvpController.rewindTenWords();
            syncRsvpUi();
        });

        rsvpWpmSlider = new ModernSlider(RsvpController.MIN_WPM, RsvpController.MAX_WPM, 300);
        rsvpWpmSlider.setAccentTone(ModernSlider.AccentTone.VIOLET);
        rsvpWpmSlider.setBlockIncrement(RsvpController.STEP_WPM);
        rsvpWpmSlider.setMajorTickUnit(100);
        rsvpWpmSlider.setMinorTickCount(3);
        rsvpWpmSlider.setSnapToTicks(true);
        rsvpWpmSlider.setShowTickMarks(true);
        rsvpWpmSlider.setShowTickLabels(true);
        rsvpWpmSlider.setValueSuffix(" WPM");
        rsvpWpmSlider.setPrefWidth(210);
        rsvpWpmSlider.valueProperty().addListener((o, ov, nv) -> {
            int snapped = Math.round(nv.floatValue() / 25.0f) * 25;
            rsvpController.setWpm(snapped);
            rsvpWpmLabel.setText(rsvpController.getWpm() + " WPM");
            syncRsvpUi();
        });

        rsvpWpmLabel = new Label("300 WPM");
        rsvpWpmLabel.getStyleClass().add("type-14");
        rsvpWpmLabel.setMinWidth(Region.USE_PREF_SIZE);

        Label speedLbl = new Label("Speed:");
        speedLbl.setMinWidth(Region.USE_PREF_SIZE);
        FlowPane transport = new FlowPane(10, 6, rsvpPlayPauseBtn, rewindBtn, speedLbl, rsvpWpmSlider, rsvpWpmLabel);
        transport.setAlignment(Pos.CENTER_LEFT);

        rsvpScrubSlider = new ModernSlider(0, 100, 0);
        rsvpScrubSlider.setAccentTone(ModernSlider.AccentTone.VIOLET);
        rsvpScrubSlider.setValueSuffix("%");
        rsvpScrubSlider.setOnMousePressed(e -> rsvpScrubbing = true);
        rsvpScrubSlider.setOnMouseReleased(e -> {
            rsvpScrubbing = false;
            if (rsvpController.getWordCount() > 0) {
                int idx = (int) Math.round((rsvpScrubSlider.getValue() / 100.0) * (rsvpController.getWordCount() - 1));
                rsvpController.seekToIndex(idx);
                syncRsvpUi();
            }
        });

        rsvpProgressLabel = new Label("0 / 0 words · Time left: 0:00");
        rsvpProgressLabel.getStyleClass().addAll("type-12", "text-muted");

        VBox content = new VBox(12, intro, stage, transport, rsvpScrubSlider, rsvpProgressLabel);
        content.setPadding(new Insets(10, 0, 0, 0));
        return new AnimatedTabs.TabSpec("rsvp", "RSVP Speed Reader", content);
    }

    private void populateFeedSelector() {
        List<FeedSourceConfig> configured = context.getFeedService().loadFeedConfigs();
        List<FeedSourceConfig> options = new ArrayList<>();
        options.add(new FeedSourceConfig("ALL", "All Reputable Feeds", "", ""));
        options.addAll(configured);
        feedSelector.setItems(FXCollections.observableArrayList(options));
        feedSelector.setValue(options.get(0));
    }

    private void loadSelectedFeedsAsync() {
        if (activeFeedTask != null) {
            activeFeedTask.cancel(true);
        }
        FeedSourceConfig chosen = feedSelector.getValue();
        List<FeedSourceConfig> toFetch = (chosen == null || "ALL".equals(chosen.id()))
                ? context.getFeedService().loadFeedConfigs()
                : List.of(chosen);

        feedStatusLabel.setText("Loading RSS headlines...");
        setFeedLoading(true);
        Task<List<HeadlineItem>> task = new Task<>() {
            @Override
            protected List<HeadlineItem> call() {
                List<HeadlineItem> combined = new ArrayList<>();
                for (FeedSourceConfig feed : toFetch) {
                    if (isCancelled()) {
                        break;
                    }
                    try {
                        combined.addAll(context.getFeedService().fetchFeed(feed));
                    } catch (Exception ignored) {
                        // Continue merging other feeds gracefully.
                    }
                }
                combined.sort(Comparator.comparing(HeadlineItem::publishedAt).reversed());
                return List.copyOf(combined);
            }
        };
        activeFeedTask = task;
        task.setOnSucceeded(e -> {
            if (task != activeFeedTask) {
                return;
            }
            setFeedLoading(false);
            List<HeadlineItem> items = task.getValue();
            headlinesListView.setItems(FXCollections.observableArrayList(items));
            Motion.staggerListViewOnFirstLoad(headlinesListView, firstStaggeredLists, "headlines");
            String nowTag = TimeUtil.formatTime(
                    TimeUtil.nowInZone(context.getClock(), context.getSettings().city().zoneId()).toLocalTime(),
                    context.getSettings().timeFormat().is24Hour());
            if (items.isEmpty()) {
                feedStatusLabel.setText("Feeds unavailable offline — use Offline Sample or paste a cached URL.");
            } else {
                feedStatusLabel.setText("Loaded " + items.size() + " headlines (" + toFetch.size()
                        + " feed(s)) · Updated " + nowTag + ".");
            }
        });
        task.setOnCancelled(e -> {
            if (task == activeFeedTask) {
                setFeedLoading(false);
            }
        });
        task.setOnFailed(e -> {
            if (task == activeFeedTask) {
                setFeedLoading(false);
                feedStatusLabel.setText("Feeds unavailable offline — use Offline Sample or paste a cached URL.");
            }
        });
        startDaemon(task, "daypulse-rss-feeds");
    }

    private void loadArticleFromUrlAsync(String url) {
        if (url == null || url.isBlank()) {
            feedStatusLabel.setText("Paste a full http(s):// article URL first.");
            return;
        }
        if (activeArticleTask != null) {
            activeArticleTask.cancel(true);
        }
        feedStatusLabel.setText("Extracting clean article prose...");
        setFeedLoading(true);
        Task<Article> task = new Task<>() {
            @Override
            protected Article call() throws Exception {
                return context.getArticleExtractor().fetchAndExtract(url);
            }
        };
        activeArticleTask = task;
        task.setOnSucceeded(e -> {
            if (task == activeArticleTask) {
                setFeedLoading(false);
                displayArticle(task.getValue(), true);
                feedStatusLabel.setText("Loaded '" + task.getValue().title() + "' (" + task.getValue().wordCount() + " words).");
            }
        });
        task.setOnCancelled(e -> {
            if (task == activeArticleTask) {
                setFeedLoading(false);
            }
        });
        task.setOnFailed(e -> {
            if (task == activeArticleTask) {
                setFeedLoading(false);
                Throwable ex = task.getException();
                feedStatusLabel.setText(ex != null && ex.getMessage() != null
                        ? ex.getMessage()
                        : "Could not extract article text from URL.");
            }
        });
        startDaemon(task, "daypulse-article-extract");
    }

    private void displayArticle(Article article, boolean logReadEvent) {
        this.currentArticle = article;
        this.highlightedAxis = null;

        articleTitleLabel.setText(article.title());
        String byline = article.byline().isBlank() ? "" : article.byline() + " · ";
        String pub = article.publishedLabel().isBlank() ? "" : article.publishedLabel() + " · ";
        articleMetaLabel.setText(byline + article.sourceName() + " · " + pub
                + article.wordCount() + " words (" + article.estimatedMinutesToRead() + " min read)");
        openExternalArticleBtn.setDisable(!article.url().startsWith("http"));

        this.currentReport = context.getLanguageAnalyzer().analyze(article);
        renderArticleTextFlow();
        renderLanguageSignals();
        loadWikipediaContextAsync(article);

        rsvpController.loadText(article.cleanText());
        syncRsvpUi();

        if (logReadEvent) {
            logArticleRead(article);
        }
    }

    private void renderLanguageSignals() {
        if (currentReport == null) {
            return;
        }
        radarCanvas.updateData(currentReport.axes(), context.resolveActiveThemeMode(), context.getMotionSettings().isReduceMotion());
        axisRowsBox.getChildren().clear();
        for (AnalysisAxis.AxisResult axis : currentReport.axes()) {
            Label nameLbl = new Label(axis.displayName());
            nameLbl.getStyleClass().add("type-12");
            Region sp = new Region();
            HBox.setHgrow(sp, Priority.ALWAYS);
            Label scoreLbl = new Label(Math.round(axis.score()) + "/100");
            scoreLbl.getStyleClass().add("type-12");
            HBox top = new HBox(6, nameLbl, sp, scoreLbl);

            ProgressBar bar = new ProgressBar(axis.score() / 100.0);
            bar.getStyleClass().add("dp-signal-bar");
            bar.setMaxWidth(Double.MAX_VALUE);
            bar.setPrefHeight(7);

            VBox rowCard = new VBox(4, top, bar);
            rowCard.getStyleClass().add("glass-card-subtle");
            rowCard.setPadding(new Insets(8, 10, 8, 10));
            rowCard.setStyle("-fx-cursor: hand;");
            rowCard.setOnMouseClicked(e -> selectSignalAxis(axis, true));
            axisRowsBox.getChildren().add(rowCard);
        }
        if (!signalsFirstStaggered && !axisRowsBox.getChildren().isEmpty()) {
            signalsFirstStaggered = true;
            Motion.stagger(axisRowsBox.getChildren());
        }
    }

    private void selectSignalAxis(AnalysisAxis.AxisResult axis, boolean jumpToReader) {
        this.highlightedAxis = axis;
        radarCanvas.setSelectedAxisId(axis == null ? "" : axis.axisId());
        if (axis == null) {
            axisDetailLabel.setText("Click any axis row or radar label to inspect and highlight matching phrases.");
        } else {
            String matchesPreview = axis.matchedPhrases().isEmpty()
                    ? "No literal phrases highlighted."
                    : "Triggers: " + String.join(", ", axis.matchedPhrases().stream().limit(10).toList());
            axisDetailLabel.setText(axis.displayName() + " (" + Math.round(axis.score()) + "/100)\n"
                    + axis.explanation() + "\n" + matchesPreview);
        }
        applyAxisHighlight(axis);
        if (jumpToReader && axis != null && !axis.matchedPhrases().isEmpty()) {
            inspectorTabs.selectTab("reader");
        }
    }

    private void applyAxisHighlight(AnalysisAxis.AxisResult axis) {
        this.highlightedAxis = axis;
        HBox highlightBar = (HBox) highlightBannerLabel.getUserData();
        if (axis == null || axis.matchedPhrases().isEmpty()) {
            highlightBar.setVisible(false);
            highlightBar.setManaged(false);
            radarCanvas.setSelectedAxisId("");
        } else {
            highlightBannerLabel.setText("Highlighting " + axis.displayName()
                    + " (" + axis.matchedPhrases().size() + " distinct phrases)");
            highlightBar.setVisible(true);
            highlightBar.setManaged(true);
        }
        renderArticleTextFlow();
    }

    private void renderArticleTextFlow() {
        if (articleTextFlow == null) {
            return;
        }
        articleTextFlow.getChildren().clear();
        if (currentArticle == null) {
            return;
        }
        boolean dark = context.resolveActiveThemeMode() == ThemeMode.DARK;
        Color bodyColor = dark ? Color.rgb(232, 236, 244, 0.94) : Color.rgb(27, 34, 51, 0.94);
        Color highlightColor = dark ? Color.web("#FBBF24") : Color.web("#B45309");

        Pattern highlightPattern = buildHighlightPattern(highlightedAxis);
        List<String> paragraphs = currentArticle.paragraphs();
        for (int i = 0; i < paragraphs.size(); i++) {
            String p = paragraphs.get(i);
            appendParagraphSpans(p, highlightPattern, bodyColor, highlightColor);
            if (i + 1 < paragraphs.size()) {
                Text nl = new Text("\n\n");
                articleTextFlow.getChildren().add(nl);
            }
        }
    }

    private void appendParagraphSpans(String paragraph, Pattern pattern, Color normalColor, Color highlightColor) {
        if (pattern == null) {
            Text t = new Text(paragraph);
            t.setFont(Font.font("Inter", readerFontSizePx));
            t.getStyleClass().add("article-body-text");
            t.setFill(normalColor);
            articleTextFlow.getChildren().add(t);
            return;
        }
        Matcher m = pattern.matcher(paragraph);
        int cursor = 0;
        while (m.find()) {
            if (m.start() > cursor) {
                Text pre = new Text(paragraph.substring(cursor, m.start()));
                pre.setFont(Font.font("Inter", readerFontSizePx));
                pre.getStyleClass().add("article-body-text");
                pre.setFill(normalColor);
                articleTextFlow.getChildren().add(pre);
            }
            Text hit = new Text(paragraph.substring(m.start(), m.end()));
            hit.setFont(Font.font("Inter", FontWeight.BOLD, readerFontSizePx));
            hit.setFill(highlightColor);
            hit.setUnderline(true);
            articleTextFlow.getChildren().add(hit);
            cursor = m.end();
        }
        if (cursor < paragraph.length()) {
            Text tail = new Text(paragraph.substring(cursor));
            tail.setFont(Font.font("Inter", readerFontSizePx));
            tail.getStyleClass().add("article-body-text");
            tail.setFill(normalColor);
            articleTextFlow.getChildren().add(tail);
        }
    }

    private static Pattern buildHighlightPattern(AnalysisAxis.AxisResult axis) {
        if (axis == null || axis.matchedPhrases().isEmpty()) {
            return null;
        }
        List<String> quotedPatterns = axis.matchedPhrases().stream()
                .filter(p -> p != null && p.length() >= 2)
                .distinct()
                .sorted(Comparator.comparingInt(String::length).reversed())
                .limit(45)
                .map(p -> p.matches("[A-Za-z0-9 '-]+") ? ("\\b" + Pattern.quote(p) + "\\b") : Pattern.quote(p))
                .toList();
        if (quotedPatterns.isEmpty()) {
            return null;
        }
        return Pattern.compile("(" + String.join("|", quotedPatterns) + ")", Pattern.CASE_INSENSITIVE);
    }

    private void loadWikipediaContextAsync(Article article) {
        if (activeWikiTask != null) {
            activeWikiTask.cancel(true);
        }
        wikiCardsBox.getChildren().clear();
        wikiStatusLabel.setText("Fetching neutral Wikipedia background summaries...");
        Task<List<WikipediaService.WikiSummary>> task = new Task<>() {
            @Override
            protected List<WikipediaService.WikiSummary> call() {
                return context.getWikipediaService().fetchContextCards(article, 3);
            }
        };
        activeWikiTask = task;
        task.setOnSucceeded(e -> {
            if (task == activeWikiTask) {
                renderWikiCards(task.getValue());
            }
        });
        task.setOnFailed(e -> {
            if (task == activeWikiTask) {
                wikiStatusLabel.setText("Wikipedia summaries unavailable offline.");
            }
        });
        startDaemon(task, "daypulse-wiki-context");
    }

    private void renderWikiCards(List<WikipediaService.WikiSummary> summaries) {
        wikiCardsBox.getChildren().clear();
        if (summaries == null || summaries.isEmpty()) {
            wikiStatusLabel.setText("No Wikipedia context cards matched or host offline.");
            return;
        }
        wikiStatusLabel.setText("Loaded " + summaries.size() + " Wikipedia context card(s).");
        for (WikipediaService.WikiSummary sum : summaries) {
            VBox card = new VBox(8);
            card.getStyleClass().add("glass-card-subtle");

            HBox top = new HBox(10);
            top.setAlignment(Pos.CENTER_LEFT);

            Label titleLbl = new Label(sum.title());
            titleLbl.getStyleClass().addAll("font-serif", "type-16");
            Label descLbl = new Label(sum.description());
            descLbl.getStyleClass().addAll("type-12", "text-muted");
            VBox titles = new VBox(2, titleLbl, descLbl);
            HBox.setHgrow(titles, Priority.ALWAYS);

            if (sum.status() == WikipediaService.SummaryStatus.DISAMBIGUATION) {
                top.getChildren().addAll(titles, new Chip("Disambiguation", "chip-amber", null));
            } else {
                top.getChildren().add(titles);
            }

            if (!sum.thumbnailUrl().isBlank()) {
                ImageView iv = new ImageView();
                iv.setFitWidth(56);
                iv.setFitHeight(56);
                iv.setPreserveRatio(true);
                Rectangle clip = new Rectangle(56, 56);
                clip.setArcWidth(10);
                clip.setArcHeight(10);
                iv.setClip(clip);
                top.getChildren().add(0, iv);
                Thread imgThread = new Thread(() -> context.getArtworkCache()
                        .loadThumbnail(sum.thumbnailUrl(), 112)
                        .ifPresent(img -> Platform.runLater(() -> iv.setImage(img))),
                        "daypulse-wiki-thumb");
                imgThread.setDaemon(true);
                imgThread.start();
            }

            Label extractLbl = new Label(sum.extract());
            extractLbl.getStyleClass().add("type-12");
            extractLbl.setWrapText(true);

            Button openWikiBtn = new Button("Read Full Article on Wikipedia");
            openWikiBtn.getStyleClass().addAll("dp-secondary-btn", "type-12");
            openWikiBtn.setOnAction(e -> context.getEventBus().publish(
                    new DayPulseEvent.OpenExternalUrlRequested(context.getClock().instant(), sum.pageUrl())));

            card.getChildren().addAll(top, extractLbl, openWikiBtn);
            wikiCardsBox.getChildren().add(card);
        }
        if (!wikiFirstStaggered && !wikiCardsBox.getChildren().isEmpty()) {
            wikiFirstStaggered = true;
            Motion.stagger(wikiCardsBox.getChildren());
        }
    }

    private void setupRsvpLoop() {
        rsvpListener = (dtSeconds, nowNanos) -> {
            long elapsedNanos = Math.round(dtSeconds * 1_000_000_000.0);
            if (rsvpController.onFrame(elapsedNanos)) {
                syncRsvpUi();
            } else if (!rsvpController.isPlaying()) {
                FrameClock.getInstance().unregister(this.rsvpListener);
                syncRsvpUi();
            }
        };
    }

    private void toggleRsvpPlayback() {
        rsvpController.togglePlayPause();
        if (rsvpController.isPlaying() && rsvpListener != null) {
            FrameClock.getInstance().register(rsvpListener);
        } else {
            FrameClock.getInstance().unregister(rsvpListener);
        }
        syncRsvpUi();
    }

    private void syncRsvpUi() {
        if (rsvpPrefixLabel == null) {
            return;
        }
        RsvpController.RsvpWord word = rsvpController.getCurrentWord();
        rsvpPrefixLabel.setText(word.prefix());
        rsvpOrpLabel.setText(word.orpChar().isEmpty() ? "—" : word.orpChar());
        rsvpSuffixLabel.setText(word.suffix());
        rsvpPlayPauseBtn.setText(rsvpController.isPlaying() ? "Pause" : "Play");

        int count = rsvpController.getWordCount();
        int idx = count > 0 ? rsvpController.getCurrentIndex() + 1 : 0;
        int remSec = rsvpController.getEstimatedRemainingSeconds();
        rsvpProgressLabel.setText(String.format(Locale.ROOT,
                "%d / %d words  ·  Time left: %d:%02d", idx, count, remSec / 60, remSec % 60));

        if (!rsvpScrubbing && count > 1) {
            rsvpScrubSlider.setValue((rsvpController.getCurrentIndex() * 100.0) / (count - 1));
        }
    }

    private void logArticleRead(Article article) {
        if (readLog.isEmpty() || !readLog.get(0).url().equals(article.url())) {
            readLog.add(0, new ReadLogEntry(article.title(), article.url(), article.wordCount(), context.getClock().instant()));
            context.getEventBus().publish(new DayPulseEvent.ArticleRead(
                    context.getClock().instant(), article.title(), article.url(), article.wordCount()));
        }
    }

    private void loadBuiltInSampleArticle() {
        String p1 = "Community solar battery microgrids expanded across twelve villages in northern Bangladesh this quarter, bringing steady daytime electricity to workshops and irrigation pumps.";
        String p2 = "According to Dr. Rahim, director of the rural energy program, battery costs fell eighteen percent compared with previous installations. \"Shared storage helps small farms keep grain mills running past dusk,\" Dr. Rahim said.";
        String p3 = "However, independent grid engineers caution that monsoon cloud cover could reduce output partially during July, and maintenance cooperatives will require ongoing training.";
        String body = p1 + "\n\n" + p2 + "\n\n" + p3;
        Article sample = new Article(
                "https://en.wikipedia.org/wiki/Bangladesh",
                "Community Solar Microgrids Expand Across Northern Bangladesh",
                "Sample Offline Digest",
                "DayPulse Sample",
                "2026-12-05",
                List.of(p1, p2, p3),
                body,
                body.split("\\s+").length,
                2);
        displayArticle(sample, false);
    }

    private void setFeedLoading(boolean loading) {
        if (feedLoadingSpinner != null) {
            feedLoadingSpinner.setVisible(loading);
            feedLoadingSpinner.setManaged(loading);
        }
    }

    private void cancelTasks() {
        setFeedLoading(false);
        if (activeFeedTask != null) {
            activeFeedTask.cancel(true);
        }
        if (activeArticleTask != null) {
            activeArticleTask.cancel(true);
        }
        if (activeWikiTask != null) {
            activeWikiTask.cancel(true);
        }
    }

    private static void startDaemon(Task<?> task, String name) {
        Thread t = new Thread(task, name);
        t.setDaemon(true);
        t.start();
    }
}
