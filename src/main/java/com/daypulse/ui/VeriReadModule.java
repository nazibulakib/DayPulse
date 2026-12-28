package com.daypulse.ui;

import com.daypulse.logic.AppContext;
import com.daypulse.interfaces.DayPulseEvent;
import com.daypulse.abstracts.DayPulseModule;
import com.daypulse.model.DigestSection;
import com.daypulse.model.ThemeMode;
import com.daypulse.model.Article;
import com.daypulse.model.FeedSourceConfig;
import com.daypulse.model.HeadlineItem;
import com.daypulse.logic.RsvpController;
import com.daypulse.fetcher.WikipediaService;
import com.daypulse.logic.TimeUtil;
import com.daypulse.io.HtmlEscape;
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
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TextField;
import javafx.scene.image.Image;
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
import java.util.List;
import java.util.Locale;

/**
 * VeriRead workspace: curated RSS headlines, clean article extraction without WebView HTML injection,
 * Wikipedia REST context cards, and an AnimationTimer-driven 200–600 WPM RSVP reader.
 */
public class VeriReadModule extends DayPulseModule {

    private record ReadLogEntry(String title, String url, int wordCount, Instant readAt) {
    }

    private final AppContext context;
    private final RsvpController rsvpController = new RsvpController();
    private final List<ReadLogEntry> readLog = new ArrayList<>();
    private List<HeadlineItem> headlineItems = List.of();

    private FrameClock.FrameListener rsvpListener;

    private ComboBox<FeedSourceConfig> feedSelector;
    private TextField urlField;
    private Label feedStatusLabel;
    private ProgressRing feedLoadingSpinner;
    private ListView<HeadlineItem> headlinesListView;

    private Label articleTitleLabel;
    private Label articleMetaLabel;
    private Button openExternalArticleBtn;
    private SegmentedControl<Integer> readerSizeSegment;
    private int readerFontSizePx = 14;
    private TextFlow articleTextFlow;

    private VBox wikiCardsBox;
    private Label wikiStatusLabel;

    private Label rsvpPrefixLabel;
    private Label rsvpOrpLabel;
    private Label rsvpSuffixLabel;
    private Button rsvpPlayPauseBtn;
    private ModernSlider rsvpWpmSlider;
    private ModernSlider rsvpScrubSlider;
    private Label rsvpProgressLabel;
    private boolean rsvpScrubbing = false;

    private AnimatedTabs inspectorTabs;
    private boolean wikiFirstStaggered;

    private Article currentArticle;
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
        if (headlinesListView != null && headlineItems.isEmpty()) {
            loadSelectedFeedsAsync();
        }
    }

    @Override
    public void onHide() {
        rsvpController.pause();
        FrameClock.getInstance().unregister(rsvpListener);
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
        headlinesListView.getStyleClass().add("headline-list");
        headlinesListView.setPrefHeight(335);
        headlinesListView.setMinHeight(210);
        headlinesListView.setPlaceholder(StateBanner.placeholder(
                "No headlines loaded. Click Offline Sample or Refresh Feeds."));
        headlinesListView.setCellFactory(listView -> new ListCell<>() {
            @Override
            protected void updateItem(HeadlineItem item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) {
                    setGraphic(null);
                    setText(null);
                    setAccessibleText(null);
                } else {
                    Label titleLbl = new Label(item.title());
                    titleLbl.setWrapText(true);
                    titleLbl.getStyleClass().add("type-14");
                    String age = TimeUtil.formatRelativeAge(item.publishedAt(), context.getClock().instant());
                    Chip sourceBadge = new Chip(item.sourceName() + " · " + age, "chip-blue", null);
                    sourceBadge.setMinWidth(Region.USE_PREF_SIZE);
                    sourceBadge.setMaxWidth(Region.USE_PREF_SIZE);
                    VBox cellBox = new VBox(3, titleLbl, sourceBadge);
                    cellBox.setPadding(new Insets(4, 2, 4, 2));
                    cellBox.prefWidthProperty().bind(listView.widthProperty().subtract(34));
                    setGraphic(cellBox);
                    setText(null);
                    setAccessibleText(item.title() + ", " + item.sourceName());
                }
            }
        });
        headlinesListView.setOnMouseClicked(event -> {
            HeadlineItem selected = headlinesListView.getSelectionModel().getSelectedItem();
            if (selected != null && event.getClickCount() >= 1) {
                urlField.setText(selected.link());
                loadArticleFromUrlAsync(selected.link());
            }
        });
        VBox.setVgrow(headlinesListView, Priority.ALWAYS);
        card.getChildren().addAll(head, feedStatusRow, headlinesListView);
        return card;
    }

    private Card buildReaderTabsCard() {
        Card card = new Card(10);
        HBox.setHgrow(card, Priority.ALWAYS);
        card.setMaxWidth(Double.MAX_VALUE);

        inspectorTabs = new AnimatedTabs();
        inspectorTabs.setAccentTone(ModernSlider.AccentTone.PRIMARY);
        VBox.setVgrow(inspectorTabs, Priority.ALWAYS);

        inspectorTabs.setTabs(List.of(
                buildReaderTab(),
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
        readerSizeSegment.setAccentTone(ModernSlider.AccentTone.PRIMARY);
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

        articleTextFlow = new TextFlow();
        articleTextFlow.setLineSpacing(5.0);
        articleTextFlow.setPadding(new Insets(6, 10, 12, 4));

        ScrollPane scroller = new ScrollPane(articleTextFlow);
        scroller.setFitToWidth(true);
        VBox.setVgrow(scroller, Priority.ALWAYS);

        VBox content = new VBox(10, articleTitleLabel, metaBar, scroller);
        content.setPadding(new Insets(10, 0, 0, 0));
        return new AnimatedTabs.TabSpec("reader", "Article Reader", content);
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
        rsvpWpmSlider.setAccentTone(ModernSlider.AccentTone.PRIMARY);
        rsvpWpmSlider.setBlockIncrement(RsvpController.STEP_WPM);
        rsvpWpmSlider.setMajorTickUnit(100);
        rsvpWpmSlider.setMinorTickCount(3);
        rsvpWpmSlider.setSnapToTicks(true);
        rsvpWpmSlider.setShowTickMarks(false);
        rsvpWpmSlider.setShowTickLabels(false);
        rsvpWpmSlider.setValueSuffix(" WPM");
        rsvpWpmSlider.setPrefWidth(210);
        rsvpWpmSlider.valueProperty().addListener((o, ov, nv) -> {
            int snapped = Math.round(nv.floatValue() / 25.0f) * 25;
            rsvpController.setWpm(snapped);
            syncRsvpUi();
        });

        Label speedLbl = new Label("Speed:");
        speedLbl.setMinWidth(Region.USE_PREF_SIZE);
        HBox speedControl = new HBox(8, speedLbl, rsvpWpmSlider);
        speedControl.setAlignment(Pos.CENTER_LEFT);
        FlowPane transport = new FlowPane(10, 6, rsvpPlayPauseBtn, rewindBtn, speedControl);
        transport.setAlignment(Pos.CENTER_LEFT);

        rsvpScrubSlider = new ModernSlider(0, 100, 0);
        rsvpScrubSlider.setAccentTone(ModernSlider.AccentTone.PRIMARY);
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
                combined.sort(new Comparator<HeadlineItem>() {
                    @Override
                    public int compare(HeadlineItem a, HeadlineItem b) {
                        return b.publishedAt().compareTo(a.publishedAt());
                    }
                });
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
            headlineItems = items;
            headlinesListView.setItems(FXCollections.observableArrayList(items));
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
        articleTitleLabel.setText(article.title());
        String byline = article.byline().isBlank() ? "" : article.byline() + " · ";
        String pub = article.publishedLabel().isBlank() ? "" : article.publishedLabel() + " · ";
        articleMetaLabel.setText(byline + article.sourceName() + " · " + pub
                + article.wordCount() + " words (" + article.estimatedMinutesToRead() + " min read)");
        openExternalArticleBtn.setDisable(!article.url().startsWith("http"));

        renderArticleTextFlow();
        loadWikipediaContextAsync(article);

        rsvpController.loadText(article.cleanText());
        syncRsvpUi();

        if (logReadEvent) {
            logArticleRead(article);
        }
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
        List<String> paragraphs = currentArticle.paragraphs();
        for (int i = 0; i < paragraphs.size(); i++) {
            Text paragraph = new Text(paragraphs.get(i));
            paragraph.setFont(Font.font("Inter", readerFontSizePx));
            paragraph.getStyleClass().add("article-body-text");
            paragraph.setFill(bodyColor);
            articleTextFlow.getChildren().add(paragraph);
            if (i + 1 < paragraphs.size()) {
                Text nl = new Text("\n\n");
                articleTextFlow.getChildren().add(nl);
            }
        }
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
                Thread imgThread = new Thread(() -> {
                    Image img = context.getArtworkCache().loadThumbnail(sum.thumbnailUrl(), 112);
                    if (img != null) {
                        Platform.runLater(() -> iv.setImage(img));
                    }
                }, "daypulse-wiki-thumb");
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

    public Article getActiveArticle() {
        return currentArticle;
    }

    public List<HeadlineItem> getHeadlineItems() {
        return headlineItems == null ? List.of() : List.copyOf(headlineItems);
    }

    public String getSelectedFeedName() {
        FeedSourceConfig cfg = feedSelector != null ? feedSelector.getValue() : null;
        return cfg != null ? cfg.name() : "All Feeds";
    }

    public String getRsvpStatusSummary() {
        String state = rsvpController.isPlaying() ? "Playing" : "Paused";
        return state + " at " + rsvpController.getWpm() + " WPM ("
                + rsvpController.getCurrentIndex() + "/" + rsvpController.getWordCount() + " words)";
    }

    public int getReaderFontSizePx() {
        return readerFontSizePx;
    }

    public String getActiveInspectorTabLabel() {
        if (inspectorTabs == null) {
            return "Article";
        }
        int idx = inspectorTabs.getSelectedIndex();
        List<AnimatedTabs.TabSpec> list = inspectorTabs.getTabs();
        if (idx >= 0 && idx < list.size()) {
            return list.get(idx).label();
        }
        return "Article";
    }

    private static void startDaemon(Task<?> task, String name) {
        Thread t = new Thread(task, name);
        t.setDaemon(true);
        t.start();
    }
}
