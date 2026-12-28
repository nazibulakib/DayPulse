package com.daypulse.ui;

import com.daypulse.logic.AppContext;
import com.daypulse.logic.ModuleRegistry;
import com.daypulse.model.Recipe;
import com.daypulse.interfaces.DayPulseEvent;
import com.daypulse.abstracts.DayPulseModule;
import com.daypulse.model.DigestSection;
import com.daypulse.model.Settings;
import com.daypulse.model.ThemeMode;
import com.daypulse.exception.VaultException;
import com.daypulse.model.CourseStudyTask;
import com.daypulse.model.DailyActionTask;
import com.daypulse.model.FocusPhase;
import com.daypulse.logic.FocusTimer;
import com.daypulse.model.LabAssignmentTask;
import com.daypulse.abstracts.StudyItem;
import com.daypulse.logic.StudyPlannerEngine;
import com.daypulse.model.StudyPriority;
import com.daypulse.model.StudyTaskRecord;
import com.daypulse.model.Article;
import com.daypulse.model.MoodProfile;
import com.daypulse.logic.TimeUtil;
import com.daypulse.model.CommuteAdvice;
import com.daypulse.logic.CommuteAdvisor;
import com.daypulse.model.CommuteWindow;
import com.daypulse.model.WeatherSnapshot;
import com.daypulse.io.HtmlEscape;
import javafx.application.Platform;
import javafx.collections.FXCollections;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.TextField;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.media.AudioClip;

import java.net.URL;
import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Study &amp; Focus workspace: priority task planner integrated with VeriRead / CookShift
 * quick-add links, weather-aware outdoor break hints, focus radio, and Deep Focus timer.
 */
public class StudyFocusModule extends DayPulseModule {

    private static final Logger LOG = Logger.getLogger(StudyFocusModule.class.getName());

    private static final String FILTER_ALL = "ALL";
    private static final String FILTER_PENDING = "PENDING";
    private static final String FILTER_DONE = "DONE";

    private final AppContext context;
    private ModuleRegistry registry;
    private final FocusTimer focusTimer;
    private final FocusRingCanvas focusRing = new FocusRingCanvas();

    private final List<StudyItem> allTasks = new ArrayList<>();
    private final Set<String> firstStaggeredLists = new HashSet<>();
    private boolean tasksLoaded = false;

    private String activeFocusTaskId = "";
    private String activeFilter = FILTER_ALL;
    private int focusMinutesToday = 0;

    private final FrameClock.FrameListener timerFrameListener = this::onFocusTimerFrame;
    private boolean tickerActive = false;
    private double focusTickAccum = 0.0;
    private AudioClip chimeClip;

    private Chip doneSummaryChip;
    private Chip sprintsSummaryChip;
    private Chip focusMinChip;
    private StackPane progressTrack;
    private Region progressFill;
    private Label progressPctLabel;

    private TextField taskTitleField;
    private ComboBox<String> taskTypeCombo;
    private ComboBox<StudyPriority> priorityCombo;
    private Stepper sprintsStepper;

    private Button quickReadBtn;
    private Button quickCookBtn;
    private String suggestedReadTitle = "";
    private String suggestedCookTitle = "";

    private SegmentedControl<String> filterSegment;
    private ListView<StudyItem> taskListView;
    private Button clearDoneBtn;

    private Label activeTaskBannerLabel;
    private SegmentedControl<Integer> sprintModeSegment;
    private Button startPauseBtn;
    private Button resetTimerBtn;
    private Button skipBreakBtn;
    private Label breakReminderLabel;
    private Label outdoorSlotSuggestionLabel;
    private ToggleSwitch playFocusMusicCheck;
    private ComboBox<FocusPresetChoice> focusRadioChoiceCombo;
    private ToggleSwitch lowerBreakMusicCheck;

    private record FocusPresetChoice(int slot, String displayLabel) {
        @Override
        public String toString() {
            return displayLabel;
        }
    }

    public StudyFocusModule(AppContext context) {
        super(
                "focus",
                "Study & Focus",
                "Priority study planner linked with Deep Focus sprints, breaks, and focus radio",
                "chip-primary");
        this.context = context;
        this.focusTimer = new FocusTimer(context.getClock());

        context.getEventBus().subscribe(DayPulseEvent.SettingsChanged.class,
                e -> Platform.runLater(this::refreshAll));
        context.getEventBus().subscribe(DayPulseEvent.WeatherUpdated.class,
                e -> Platform.runLater(this::refreshAll));
        context.getEventBus().subscribe(DayPulseEvent.DemoOverridesChanged.class,
                e -> Platform.runLater(this::refreshAll));
        context.getEventBus().subscribe(DayPulseEvent.ArticleRead.class,
                e -> Platform.runLater(this::refreshCrossModuleLinks));
        context.getEventBus().subscribe(DayPulseEvent.RecipeScaled.class,
                e -> Platform.runLater(this::refreshCrossModuleLinks));
    }

    public void setModuleRegistry(ModuleRegistry registry) {
        this.registry = registry;
        Platform.runLater(this::refreshCrossModuleLinks);
    }

    @Override
    public Node createIcon() {
        return SvgIcons.sized(SvgIcons.Icon.CHECK_SQUARE, 20);
    }

    @Override
    protected Node buildView() {
        loadChimeClip();
        ensureTasksLoaded();
        focusMinutesToday = Math.max(focusMinutesToday, context.getStreakTracker().getTodayRecord().focusMinutes());

        VBox content = new VBox(12);
        content.setMaxWidth(1080);
        content.setPadding(new Insets(2, 0, 8, 0));

        HBox columns = new HBox(16, buildPlannerColumn(), buildFocusCard());
        columns.setAlignment(Pos.TOP_LEFT);
        content.getChildren().add(columns);

        StackPane wrapper = new StackPane(content);
        wrapper.setAlignment(Pos.TOP_CENTER);
        return wrapper;
    }

    @Override
    public void onShow() {
        ensureTasksLoaded();
        refreshCrossModuleLinks();
        refreshFocusPresetOptions();
        refreshAll();
        focusRing.startAnimation();
        startTickerIfNeeded();
    }

    @Override
    public void onHide() {
        focusRing.stopAnimation();
        stopTicker();
    }

    @Override
    public DigestSection toDigestSection() {
        ensureTasksLoaded();
        int done = StudyPlannerEngine.countCompleted(allTasks);
        int pending = StudyPlannerEngine.countPending(allTasks);
        int sprints = StudyPlannerEngine.countCompletedSprints(allTasks);
        StudyItem next = StudyPlannerEngine.nextSuggestedTask(allTasks);
        String nextText = next != null ? next.getTitle() : "All planned tasks finished";

        String plain = String.format(Locale.ROOT,
                "%d done, %d pending · %d sprints · %d focus min",
                done, pending, sprints, focusMinutesToday);
        String html = "<p>Tasks finished: <strong>" + done + " / " + allTasks.size()
                + "</strong> &middot; Sprints completed: <strong>" + sprints
                + "</strong> &middot; Focus time: <strong>" + focusMinutesToday + " min</strong></p>"
                + "<p>Next priority: <strong>" + HtmlEscape.escape(nextText) + "</strong></p>";
        return new DigestSection("focus", "Study & Focus", "#38BDF8", html, plain, 4);
    }

    private VBox buildPlannerColumn() {
        VBox col = new VBox(12);
        HBox.setHgrow(col, Priority.ALWAYS);
        col.setMinWidth(430);
        col.setMaxWidth(Double.MAX_VALUE);

        col.getChildren().addAll(buildPlanSummaryAndAddCard(), buildTaskQueueCard());
        return col;
    }

    private Card buildPlanSummaryAndAddCard() {
        Card card = new Card(10);

        Label title = new Label("Study & Focus Plan");
        title.getStyleClass().addAll("font-serif", "type-20");

        doneSummaryChip = new Chip("0 / 0 Done", "chip-mint", null);
        sprintsSummaryChip = new Chip("0 sprints", "chip-primary", null);
        focusMinChip = new Chip("0 min", null, null);

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        FlowPane chips = new FlowPane(6, 6, doneSummaryChip, sprintsSummaryChip, focusMinChip);
        chips.setAlignment(Pos.CENTER_RIGHT);

        HBox header = new HBox(10, title, spacer, chips);
        header.setAlignment(Pos.CENTER_LEFT);

        progressTrack = new StackPane();
        progressTrack.setAlignment(Pos.CENTER_LEFT);
        progressTrack.setMinHeight(7);
        progressTrack.setMaxHeight(7);
        progressTrack.getStyleClass().add("study-progress-track");

        progressFill = new Region();
        progressFill.setMinHeight(7);
        progressFill.setMaxHeight(7);
        progressFill.setMinWidth(0);
        progressFill.setMaxWidth(Region.USE_PREF_SIZE);
        progressFill.getStyleClass().add("study-progress-fill");
        progressFill.setPrefWidth(0);
        progressTrack.getChildren().add(progressFill);
        HBox.setHgrow(progressTrack, Priority.ALWAYS);
        progressTrack.widthProperty().addListener((o, ov, nv) ->
                progressFill.setPrefWidth(nv.doubleValue() * (StudyPlannerEngine.completionPercent(allTasks) / 100.0)));

        progressPctLabel = new Label("0%");
        progressPctLabel.getStyleClass().addAll("type-12", "text-muted", "tabular-nums");
        progressPctLabel.setMinWidth(Region.USE_PREF_SIZE);

        HBox progressRow = new HBox(10, progressTrack, progressPctLabel);
        progressRow.setAlignment(Pos.CENTER_LEFT);

        // Add task form
        taskTitleField = new TextField();
        taskTitleField.setPromptText("Add lecture review, coding lab, or reading goal...");
        taskTitleField.getStyleClass().add("dp-field");
        taskTitleField.setOnAction(e -> handleAddTask());
        HBox.setHgrow(taskTitleField, Priority.ALWAYS);

        taskTypeCombo = new ModernComboBox<>();
        taskTypeCombo.setItems(FXCollections.observableArrayList(
                "Coursework", "Lab / Coding", "Reading / Prep"));
        taskTypeCombo.setValue("Coursework");
        taskTypeCombo.setPrefWidth(174);
        taskTypeCombo.setMinWidth(164);

        priorityCombo = new ModernComboBox<>();
        priorityCombo.setItems(FXCollections.observableArrayList(StudyPriority.HIGH, StudyPriority.NORMAL));
        priorityCombo.setValue(StudyPriority.HIGH);
        priorityCombo.setPrefWidth(124);
        priorityCombo.setMinWidth(112);

        sprintsStepper = new Stepper(1, 6, 2, 1);
        sprintsStepper.setDisplayMinWidth(84);
        sprintsStepper.setValueFormatter(v -> v + " spr");
        Tooltip.install(sprintsStepper, ModernTooltip.create("Estimated focus sprints (1–6)"));

        Button addBtn = new Button("Add");
        addBtn.getStyleClass().add("dp-primary-btn");
        addBtn.setMinWidth(Region.USE_PREF_SIZE);
        addBtn.setOnAction(e -> handleAddTask());
        MotionTokens.installPressScale(addBtn, this::isReduceMotion);

        HBox addRowPrimary = new HBox(8, taskTitleField, addBtn);
        addRowPrimary.setAlignment(Pos.CENTER_LEFT);

        HBox addRowOptions = new HBox(8, taskTypeCombo, priorityCombo, sprintsStepper);
        addRowOptions.setAlignment(Pos.CENTER_LEFT);

        // Cross-module support strip
        Label linkCaption = new Label("From your day:");
        linkCaption.getStyleClass().addAll("type-12", "text-muted");
        linkCaption.setMinWidth(Region.USE_PREF_SIZE);

        quickReadBtn = new Button("+ Read active article");
        quickReadBtn.getStyleClass().addAll("chip-btn", "type-12");
        quickReadBtn.setMinWidth(Region.USE_PREF_SIZE);
        quickReadBtn.setTooltip(ModernTooltip.create("Add current VeriRead article to your focus queue"));
        quickReadBtn.setOnAction(e -> addCrossModuleTask(
                "Read: " + suggestedReadTitle,
                DailyActionTask.CODE,
                "VeriRead"));
        MotionTokens.installPressScale(quickReadBtn, this::isReduceMotion);

        quickCookBtn = new Button("+ Prep active dish");
        quickCookBtn.getStyleClass().addAll("chip-btn", "type-12");
        quickCookBtn.setMinWidth(Region.USE_PREF_SIZE);
        quickCookBtn.setTooltip(ModernTooltip.create("Add current CookShift recipe prep to your focus queue"));
        quickCookBtn.setOnAction(e -> addCrossModuleTask(
                "Prep: " + suggestedCookTitle,
                DailyActionTask.CODE,
                "CookShift"));
        MotionTokens.installPressScale(quickCookBtn, this::isReduceMotion);

        FlowPane quickLinksRow = new FlowPane(8, 6, linkCaption, quickReadBtn, quickCookBtn);
        quickLinksRow.setAlignment(Pos.CENTER_LEFT);

        card.getChildren().addAll(header, progressRow, addRowPrimary, addRowOptions, quickLinksRow);
        refreshCrossModuleLinks();
        return card;
    }

    private Card buildTaskQueueCard() {
        Card card = new Card(10);
        VBox.setVgrow(card, Priority.ALWAYS);

        Label queueTitle = new Label("Task Queue");
        queueTitle.getStyleClass().addAll("font-serif", "type-16");

        filterSegment = new SegmentedControl<>(List.of(
                new SegmentedControl.Segment<>(FILTER_ALL, "All"),
                new SegmentedControl.Segment<>(FILTER_PENDING, "Pending"),
                new SegmentedControl.Segment<>(FILTER_DONE, "Done")
        ));
        filterSegment.setAccentTone(ModernSlider.AccentTone.PRIMARY);
        filterSegment.selectedValueProperty().addListener((o, ov, nv) -> {
            if (nv != null) {
                activeFilter = nv;
                refreshTaskListView();
            }
        });

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        clearDoneBtn = new Button("Clear Done");
        clearDoneBtn.getStyleClass().addAll("chip-btn", "type-12");
        clearDoneBtn.setMinWidth(Region.USE_PREF_SIZE);
        clearDoneBtn.setOnAction(e -> handleClearDone());
        MotionTokens.installPressScale(clearDoneBtn, this::isReduceMotion);

        HBox topRow = new HBox(10, queueTitle, filterSegment, spacer, clearDoneBtn);
        topRow.setAlignment(Pos.CENTER_LEFT);

        taskListView = new ListView<>();
        taskListView.getStyleClass().addAll("clean-list", "ingredient-list");
        taskListView.setPrefHeight(330);
        taskListView.setMinHeight(240);
        VBox.setVgrow(taskListView, Priority.ALWAYS);
        SmoothScroll.attachListView(taskListView);
        taskListView.setPlaceholder(new Label("No tasks match this filter yet — add one above."));
        taskListView.setCellFactory(lv -> new StudyTaskCell(lv));

        card.getChildren().addAll(topRow, taskListView);
        return card;
    }

    private Card buildFocusCard() {
        Card card = new Card(10);
        card.setPrefWidth(370);
        card.setMinWidth(335);
        card.setMaxWidth(395);

        Label title = new Label("Deep Focus");
        title.getStyleClass().addAll("font-serif", "type-20");

        sprintModeSegment = new SegmentedControl<>(List.of(
                new SegmentedControl.Segment<>(25, "25m"),
                new SegmentedControl.Segment<>(50, "50m")
        ));
        sprintModeSegment.setAccentTone(ModernSlider.AccentTone.PRIMARY);
        sprintModeSegment.selectedValueProperty().addListener((o, ov, nv) -> {
            if (nv != null) {
                focusTimer.configureSprintMinutes(nv);
                updateFocusUi();
            }
        });

        Region headerSpacer = new Region();
        HBox.setHgrow(headerSpacer, Priority.ALWAYS);
        HBox focusHeader = new HBox(8, title, headerSpacer, sprintModeSegment);
        focusHeader.setAlignment(Pos.CENTER_LEFT);

        activeTaskBannerLabel = new Label("Focused on: Pick a task from your queue");
        activeTaskBannerLabel.getStyleClass().addAll("study-active-banner", "type-12");
        activeTaskBannerLabel.setWrapText(true);
        activeTaskBannerLabel.setMaxWidth(Double.MAX_VALUE);

        StackPane ringHolder = new StackPane(focusRing);
        ringHolder.setPadding(new Insets(2, 0, 2, 0));

        startPauseBtn = new Button("Start Sprint");
        startPauseBtn.getStyleClass().add("dp-primary-btn");
        startPauseBtn.setMinWidth(Region.USE_PREF_SIZE);
        startPauseBtn.setOnAction(e -> handleStartPauseTimer());
        MotionTokens.installPressScale(startPauseBtn, this::isReduceMotion);

        resetTimerBtn = new Button("Reset");
        resetTimerBtn.getStyleClass().add("dp-secondary-btn");
        resetTimerBtn.setMinWidth(Region.USE_PREF_SIZE);
        resetTimerBtn.setOnAction(e -> handleResetTimer());
        MotionTokens.installPressScale(resetTimerBtn, this::isReduceMotion);

        skipBreakBtn = new Button("Skip Break");
        skipBreakBtn.getStyleClass().add("dp-secondary-btn");
        skipBreakBtn.setMinWidth(Region.USE_PREF_SIZE);
        skipBreakBtn.setVisible(false);
        skipBreakBtn.setManaged(false);
        skipBreakBtn.setOnAction(e -> {
            focusTimer.reset();
            context.getPlayerEngine().setSustainedAttenuation(1.0);
            stopTicker();
            updateFocusUi();
        });
        MotionTokens.installPressScale(skipBreakBtn, this::isReduceMotion);

        HBox controls = new HBox(8, startPauseBtn, resetTimerBtn, skipBreakBtn);
        controls.setAlignment(Pos.CENTER);

        breakReminderLabel = new Label("Finishing a sprint automatically logs progress onto your focused task.");
        breakReminderLabel.getStyleClass().addAll("type-12", "text-muted");
        breakReminderLabel.setWrapText(true);

        outdoorSlotSuggestionLabel = new Label("Outdoor break cue: waiting for weather data.");
        outdoorSlotSuggestionLabel.getStyleClass().addAll("type-12", "text-muted");
        outdoorSlotSuggestionLabel.setWrapText(true);

        playFocusMusicCheck = new ToggleSwitch("Play focus radio during sprints");
        playFocusMusicCheck.setAccentTone(ModernSlider.AccentTone.PRIMARY);
        playFocusMusicCheck.selectedProperty().addListener((o, ov, selected) -> {
            if (selected && focusTimer.getPhase() == FocusPhase.FOCUS && focusTimer.isRunning()) {
                triggerSelectedFocusPreset();
            } else if (!selected && focusTimer.getPhase() == FocusPhase.FOCUS
                    && context.getPlayerEngine().getState() == com.daypulse.model.PlayerState.PLAYING) {
                context.getPlayerEngine().pause();
            }
        });

        focusRadioChoiceCombo = new ModernComboBox<>();
        refreshFocusPresetOptions();
        focusRadioChoiceCombo.setMaxWidth(Double.MAX_VALUE);
        focusRadioChoiceCombo.setOnAction(e -> {
            if (playFocusMusicCheck.isSelected()
                    && focusTimer.getPhase() == FocusPhase.FOCUS
                    && focusTimer.isRunning()) {
                triggerSelectedFocusPreset();
            }
        });
        VBox focusRadioRow = new VBox(6, playFocusMusicCheck, focusRadioChoiceCombo);

        lowerBreakMusicCheck = new ToggleSwitch("Lower radio volume during breaks");
        lowerBreakMusicCheck.setAccentTone(ModernSlider.AccentTone.PRIMARY);
        lowerBreakMusicCheck.setSelected(true);
        lowerBreakMusicCheck.selectedProperty().addListener((o, ov, selected) -> {
            if (focusTimer.getPhase().isBreak()) {
                context.getPlayerEngine().setSustainedAttenuation(selected ? 0.45 : 1.0);
            }
        });

        card.getChildren().addAll(
                focusHeader,
                activeTaskBannerLabel,
                ringHolder,
                controls,
                divider(),
                breakReminderLabel,
                outdoorSlotSuggestionLabel,
                divider(),
                focusRadioRow,
                lowerBreakMusicCheck);
        return card;
    }

    private void handleAddTask() {
        String rawTitle = taskTitleField.getText();
        if (rawTitle == null || rawTitle.isBlank()) {
            Motion.shake(taskTitleField);
            return;
        }
        String categoryCode = categoryCodeFromChoice(taskTypeCombo.getValue());
        StudyPriority priority = priorityCombo.getValue() != null ? priorityCombo.getValue() : StudyPriority.NORMAL;
        int targetSprints = sprintsStepper.getValue();

        StudyItem created = StudyItem.create(
                UUID.randomUUID().toString(),
                rawTitle.trim(),
                categoryCode,
                priority,
                targetSprints,
                0,
                0,
                false,
                "");
        allTasks.add(0, created);
        activeFocusTaskId = created.getId();
        taskTitleField.clear();
        saveTasks();
        refreshAll();
    }

    private void addCrossModuleTask(String title, String categoryCode, String sourceModule) {
        if (title == null || title.isBlank()) {
            return;
        }
        String cleanTitle = title.trim();
        for (int i = 0; i < allTasks.size(); i++) {
            StudyItem existing = allTasks.get(i);
            if (!existing.isDone() && existing.getTitle().equalsIgnoreCase(cleanTitle)) {
                activeFocusTaskId = existing.getId();
                refreshAll();
                return;
            }
        }
        StudyItem created = StudyItem.create(
                UUID.randomUUID().toString(),
                cleanTitle,
                categoryCode,
                StudyPriority.NORMAL,
                1,
                0,
                0,
                false,
                sourceModule);
        allTasks.add(0, created);
        activeFocusTaskId = created.getId();
        saveTasks();
        refreshAll();
    }

    private static String categoryCodeFromChoice(String choice) {
        if ("Lab / Coding".equals(choice)) {
            return LabAssignmentTask.CODE;
        }
        if ("Reading / Prep".equals(choice)) {
            return DailyActionTask.CODE;
        }
        return CourseStudyTask.CODE;
    }

    private void toggleTaskDone(StudyItem item) {
        if (item == null) {
            return;
        }
        boolean nextDone = !item.isDone();
        item.setDone(nextDone);
        if (nextDone) {
            context.getEventBus().publish(new DayPulseEvent.StudyTaskCompleted(
                    context.getClock().instant(),
                    item.getTitle(),
                    item.getCategoryLabel()));
        }
        if (nextDone && item.getId().equals(activeFocusTaskId)) {
            StudyItem nextPending = StudyPlannerEngine.nextSuggestedTask(allTasks);
            activeFocusTaskId = nextPending != null ? nextPending.getId() : "";
        }
        saveTasks();
        refreshAll();
    }

    private void selectForFocus(StudyItem item) {
        if (item == null) {
            return;
        }
        activeFocusTaskId = item.getId();
        if (focusTimer.getPhase() == FocusPhase.IDLE && !focusTimer.isRunning() && sprintModeSegment != null) {
            int rec = item.defaultSprintMinutes();
            sprintModeSegment.selectIndex(rec >= 50 ? 1 : 0);
        }
        refreshAll();
    }

    private void deleteTask(StudyItem item) {
        if (item == null) {
            return;
        }
        allTasks.remove(item);
        if (item.getId().equals(activeFocusTaskId)) {
            StudyItem nextPending = StudyPlannerEngine.nextSuggestedTask(allTasks);
            activeFocusTaskId = nextPending != null ? nextPending.getId() : "";
        }
        saveTasks();
        refreshAll();
    }

    private void handleClearDone() {
        boolean removedAny = false;
        for (int i = allTasks.size() - 1; i >= 0; i--) {
            if (allTasks.get(i).isDone()) {
                allTasks.remove(i);
                removedAny = true;
            }
        }
        if (removedAny) {
            saveTasks();
            refreshAll();
        }
    }

    public void refreshCrossModuleLinks() {
        String articleTitle = "Today's VeriRead article";
        String recipeTitle = "Tonight's CookShift recipe";

        if (registry != null) {
            DayPulseModule readMod = registry.findById("veriread");
            if (readMod instanceof VeriReadModule veriRead) {
                Article article = veriRead.getActiveArticle();
                if (article != null && article.title() != null && !article.title().isBlank()) {
                    articleTitle = article.title().trim();
                }
            }
            DayPulseModule cookMod = registry.findById("cookshift");
            if (cookMod instanceof CookShiftModule cookShift) {
                Recipe recipe = cookShift.getActiveRecipe();
                if (recipe != null && recipe.title() != null && !recipe.title().isBlank()) {
                    recipeTitle = recipe.title().trim();
                }
            }
        }

        suggestedReadTitle = truncate(articleTitle, 44);
        suggestedCookTitle = truncate(recipeTitle, 38);
        if (quickReadBtn != null) {
            quickReadBtn.setText("+ Read: " + truncate(suggestedReadTitle, 28));
        }
        if (quickCookBtn != null) {
            quickCookBtn.setText("+ Prep: " + truncate(suggestedCookTitle, 28));
        }
    }

    private void handleStartPauseTimer() {
        FocusPhase phase = focusTimer.getPhase();
        if (phase == FocusPhase.IDLE) {
            int mins = sprintModeSegment != null && sprintModeSegment.getSelectedValue() != null
                    ? sprintModeSegment.getSelectedValue() : 25;
            if (activeFocusTaskId == null || activeFocusTaskId.isEmpty()) {
                StudyItem next = StudyPlannerEngine.nextSuggestedTask(allTasks);
                if (next != null) {
                    activeFocusTaskId = next.getId();
                    updateActiveTaskBanner();
                }
            }
            focusTimer.startSprint(mins);
            context.getPlayerEngine().setSustainedAttenuation(1.0);
            startTicker();
            if (playFocusMusicCheck.isSelected()) {
                triggerSelectedFocusPreset();
            }
        } else if (focusTimer.isRunning()) {
            focusTimer.pause();
            stopTicker();
        } else {
            focusTimer.resume();
            startTicker();
        }
        updateFocusUi();
    }

    private void triggerSelectedFocusPreset() {
        int slot = parseSelectedPresetSlot();
        context.getEventBus().publish(new DayPulseEvent.MoodSoundtrackRequested(
                context.getClock().instant(),
                new MoodProfile("focus", "Focus Preset", "Selected preset station for focus sprint"),
                false,
                slot));
    }

    private void refreshFocusPresetOptions() {
        if (focusRadioChoiceCombo == null) {
            return;
        }
        int prevSlot = parseSelectedPresetSlot();
        List<FocusPresetChoice> options = new ArrayList<>();
        List<com.daypulse.model.Station> curated = context.getCuratedStationSource().getAllBundled();
        for (int slot = 1; slot <= com.daypulse.io.StationVaultStore.MAX_PRESETS; slot++) {
            com.daypulse.model.Station saved = context.getStationVaultStore().getPresetSlot(slot);
            com.daypulse.model.Station st = null;
            if (saved != null) {
                st = saved;
            } else if (!curated.isEmpty()) {
                st = curated.get((slot - 1) % curated.size());
            }
            String label = st != null
                    ? "Preset " + slot + " · " + truncate(st.name(), 24)
                    : "Preset " + slot;
            options.add(new FocusPresetChoice(slot, label));
        }
        focusRadioChoiceCombo.setItems(FXCollections.observableArrayList(options));
        FocusPresetChoice match = options.get(0);
        for (int i = 0; i < options.size(); i++) {
            if (options.get(i).slot() == prevSlot) {
                match = options.get(i);
                break;
            }
        }
        focusRadioChoiceCombo.setValue(match);
    }

    private int parseSelectedPresetSlot() {
        if (focusRadioChoiceCombo == null || focusRadioChoiceCombo.getValue() == null) {
            return 1;
        }
        return focusRadioChoiceCombo.getValue().slot();
    }

    private void handleResetTimer() {
        focusTimer.reset();
        context.getPlayerEngine().setSustainedAttenuation(1.0);
        stopTicker();
        updateFocusUi();
    }

    private void startTickerIfNeeded() {
        if (focusTimer.isRunning()) {
            startTicker();
        }
    }

    private void startTicker() {
        if (!tickerActive) {
            tickerActive = true;
            focusTickAccum = 0.0;
            FrameClock.getInstance().register(timerFrameListener);
        }
    }

    private void stopTicker() {
        if (tickerActive) {
            tickerActive = false;
            focusTickAccum = 0.0;
            FrameClock.getInstance().unregister(timerFrameListener);
        }
    }

    private void onFocusTimerFrame(double dt, long nowNanos) {
        focusTickAccum += dt;
        if (focusTickAccum >= 1.0) {
            focusTickAccum -= Math.floor(focusTickAccum);
            handleFocusTick();
        }
    }

    private void handleFocusTick() {
        FocusTimer.CompletedEvent ev = focusTimer.tick();
        if (ev != null) {
            playCompletionChime();
            if (ev.completedPhase() == FocusPhase.FOCUS) {
                context.getPlayerEngine().duck(0.35, 2200);
                context.getPlayerEngine().setSustainedAttenuation(lowerBreakMusicCheck.isSelected() ? 0.45 : 1.0);
                focusMinutesToday += ev.durationMinutes();

                StudyItem activeTask = getActiveFocusTask();
                String label = ev.durationMinutes() + " min Deep Focus";
                if (activeTask != null) {
                    activeTask.recordSprintCompleted(ev.durationMinutes());
                    label = activeTask.getTitle() + " (" + ev.durationMinutes() + "m)";
                    saveTasks();
                }

                context.getEventBus().publish(new DayPulseEvent.FocusSessionCompleted(
                        context.getClock().instant(), ev.durationMinutes(), label));
                refreshAll();
            } else {
                context.getPlayerEngine().setSustainedAttenuation(1.0);
                stopTicker();
            }
        }
        updateFocusUi();
    }

    private void refreshAll() {
        ensureTasksLoaded();
        if (doneSummaryChip == null) {
            return;
        }
        if (activeFocusTaskId == null || activeFocusTaskId.isEmpty() || getActiveFocusTask() == null) {
            StudyItem suggested = StudyPlannerEngine.nextSuggestedTask(allTasks);
            activeFocusTaskId = suggested != null ? suggested.getId() : "";
        }

        int total = allTasks.size();
        int done = StudyPlannerEngine.countCompleted(allTasks);
        int sprints = StudyPlannerEngine.countCompletedSprints(allTasks);
        int pct = StudyPlannerEngine.completionPercent(allTasks);

        doneSummaryChip.setText(done + " / " + total + " Done");
        sprintsSummaryChip.setText(sprints + (sprints == 1 ? " sprint" : " sprints"));
        focusMinChip.setText(focusMinutesToday + " focus min");
        progressPctLabel.setText(pct + "%");

        if (progressTrack != null && progressFill != null) {
            double trackW = progressTrack.getWidth() > 0 ? progressTrack.getWidth() : 0.0;
            progressFill.setPrefWidth(trackW * (pct / 100.0));
        }

        clearDoneBtn.setDisable(done == 0);
        refreshTaskListView();
        updateActiveTaskBanner();
        updateOutdoorSlotLabel();
        updateFocusUi();
    }

    private void refreshTaskListView() {
        if (taskListView == null) {
            return;
        }
        List<StudyItem> sorted = StudyPlannerEngine.sortQueue(allTasks);
        List<StudyItem> filtered = new ArrayList<>();
        for (int i = 0; i < sorted.size(); i++) {
            StudyItem item = sorted.get(i);
            if (FILTER_PENDING.equals(activeFilter) && item.isDone()) {
                continue;
            }
            if (FILTER_DONE.equals(activeFilter) && !item.isDone()) {
                continue;
            }
            filtered.add(item);
        }
        taskListView.setItems(FXCollections.observableArrayList(filtered));
        taskListView.refresh();
        Motion.staggerListViewOnFirstLoad(taskListView, firstStaggeredLists, "tasks");
    }

    private void updateActiveTaskBanner() {
        if (activeTaskBannerLabel == null) {
            return;
        }
        StudyItem active = getActiveFocusTask();
        if (active == null) {
            activeTaskBannerLabel.setText("Focused on: Free Focus Sprint (click Focus on any task)");
        } else {
            activeTaskBannerLabel.setText("Focused on: " + active.getTitle()
                    + "  [" + active.getCategoryLabel() + " · "
                    + active.getCompletedSprints() + "/" + active.getTargetSprints() + "]");
        }
    }

    private void updateFocusUi() {
        if (startPauseBtn == null) {
            return;
        }
        Settings settings = context.getSettings();
        ThemeMode theme = context.resolveActiveThemeMode();
        FocusPhase phase = focusTimer.getPhase();
        focusRing.update(
                focusTimer.progressFraction(),
                focusTimer.formattedRemaining(),
                phase,
                focusTimer.isRunning(),
                settings.reduceMotion(),
                theme);

        if (phase == FocusPhase.IDLE) {
            startPauseBtn.setText("Start Sprint");
            skipBreakBtn.setVisible(false);
            skipBreakBtn.setManaged(false);
            breakReminderLabel.setText("Finishing a sprint logs progress to your active task & daily streak.");
        } else if (phase.isBreak()) {
            startPauseBtn.setText(focusTimer.isRunning() ? "Pause Break" : "Resume Break");
            skipBreakBtn.setVisible(true);
            skipBreakBtn.setManaged(true);
            breakReminderLabel.setText(phase == FocusPhase.LONG_BREAK
                    ? "Long break (15m): step away from screens, hydrate, or prep a meal."
                    : "Short break (5m): relax your eyes and stretch.");
        } else {
            startPauseBtn.setText(focusTimer.isRunning() ? "Pause" : "Resume");
            skipBreakBtn.setVisible(false);
            skipBreakBtn.setManaged(false);
            breakReminderLabel.setText("Single-task sprint active (" + focusTimer.getConfiguredSprintMinutes() + " min).");
        }
    }

    private void updateOutdoorSlotLabel() {
        if (outdoorSlotSuggestionLabel == null) {
            return;
        }
        WeatherSnapshot snap = context.getLatestWeatherSnapshot();
        if (snap == null) {
            outdoorSlotSuggestionLabel.setText("Outdoor break cue: waiting for Morning Pulse weather...");
            return;
        }
        Settings settings = context.getSettings();
        CommuteAdvice advice = new CommuteAdvisor(
                settings.comfortMinC(), settings.comfortMaxC(), CommuteAdvisor.DEFAULT_UV_THRESHOLD)
                .advise(snap, settings.temperatureUnit());
        CommuteWindow best = advice.bestWindow();
        boolean use24h = settings.timeFormat().is24Hour();
        String start = TimeUtil.formatTime(best.start().toLocalTime(), use24h);
        String end = TimeUtil.formatTime(best.end().toLocalTime(), use24h);
        outdoorSlotSuggestionLabel.setText(String.format(Locale.ROOT,
                "Best outdoor break window today: %s–%s (%d%s, US AQI %d)",
                start, end,
                Math.round(settings.temperatureUnit().formatValue(best.avgTempCelsius())),
                settings.temperatureUnit().getSymbol(),
                best.maxUsAqi()));
    }

    private void ensureTasksLoaded() {
        if (tasksLoaded) {
            return;
        }
        tasksLoaded = true;
        allTasks.clear();
        List<StudyTaskRecord> records = context.getVault().loadStudyTasks();
        if (records.isEmpty()) {
            allTasks.addAll(StudyPlannerEngine.defaultStarterTasks());
            saveTasks();
        } else {
            for (int i = 0; i < records.size(); i++) {
                try {
                    allTasks.add(StudyItem.fromRecord(records.get(i)));
                } catch (Exception ex) {
                    LOG.log(Level.FINE, "Skipped invalid study task record", ex);
                }
            }
        }
    }

    private void saveTasks() {
        Settings settings = context.getSettings();
        ZonedDateTime cityNow = TimeUtil.nowInZone(context.getClock(), settings.city().zoneId());
        LocalDate today = cityNow.toLocalDate();

        List<StudyTaskRecord> records = new ArrayList<>();
        for (int i = 0; i < allTasks.size(); i++) {
            records.add(allTasks.get(i).toRecord(today));
        }
        try {
            context.getVault().saveStudyTasks(records);
        } catch (VaultException ex) {
            LOG.log(Level.WARNING, "Could not save study tasks", ex);
        }
    }

    private void loadChimeClip() {
        try {
            URL url = getClass().getResource("/audio/chime.wav");
            if (url != null) {
                chimeClip = new AudioClip(url.toExternalForm());
                chimeClip.setVolume(0.55);
            }
        } catch (Throwable ex) {
            LOG.log(Level.FINE, "Optional chime clip could not load", ex);
        }
    }

    private void playCompletionChime() {
        if (!context.getSettings().alertSoundEnabled() || chimeClip == null) {
            return;
        }
        try {
            chimeClip.play();
        } catch (Throwable ex) {
            LOG.log(Level.FINE, "Could not play completion chime", ex);
        }
    }

    private boolean isReduceMotion() {
        return context.getMotionSettings().isReduceMotion() || Motion.isReduceMotion();
    }

    private static Region divider() {
        Region line = new Region();
        line.getStyleClass().add("dp-divider");
        return line;
    }

    private static String truncate(String text, int maxLen) {
        if (text == null || text.length() <= maxLen) {
            return text != null ? text : "";
        }
        return text.substring(0, Math.max(0, maxLen - 1)) + "…";
    }

    // ---- Read-only state getters for AiContextBuilder & tests ----

    public List<StudyItem> getTodayTasks() {
        ensureTasksLoaded();
        return List.copyOf(StudyPlannerEngine.sortQueue(allTasks));
    }

    public StudyItem getActiveFocusTask() {
        if (activeFocusTaskId == null || activeFocusTaskId.isEmpty()) {
            return null;
        }
        for (int i = 0; i < allTasks.size(); i++) {
            StudyItem item = allTasks.get(i);
            if (item.getId().equals(activeFocusTaskId)) {
                return item;
            }
        }
        return null;
    }

    public int getPendingTaskCount() {
        ensureTasksLoaded();
        return StudyPlannerEngine.countPending(allTasks);
    }

    public int getCompletedTaskCount() {
        ensureTasksLoaded();
        return StudyPlannerEngine.countCompleted(allTasks);
    }

    public int getCompletedSprintsToday() {
        ensureTasksLoaded();
        return StudyPlannerEngine.countCompletedSprints(allTasks);
    }

    public int getFocusMinutesToday() {
        return focusMinutesToday;
    }

    public String getFocusTimerSummary() {
        return focusTimer.getPhase().getLabel() + " (" + focusTimer.formattedRemaining() + ")";
    }

    public boolean isPlayFocusMusicEnabled() {
        return playFocusMusicCheck != null && playFocusMusicCheck.isSelected();
    }

    private final class StudyTaskCell extends ListCell<StudyItem> {

        private final ListView<StudyItem> listView;

        StudyTaskCell(ListView<StudyItem> listView) {
            this.listView = listView;
        }

        @Override
        protected void updateItem(StudyItem item, boolean empty) {
            super.updateItem(item, empty);
            if (empty || item == null) {
                setGraphic(null);
                setText(null);
                return;
            }

            boolean isFocused = item.getId().equals(activeFocusTaskId);

            IconButton doneBtn = new IconButton(
                    SvgIcons.Icon.CHECK,
                    item.isDone() ? "Mark pending" : "Mark done",
                    item.isDone() ? "Completed — click to reopen" : "Mark task complete");
            doneBtn.setActiveToggled(item.isDone());
            doneBtn.setMinWidth(Region.USE_PREF_SIZE);
            doneBtn.setOnAction(e -> toggleTaskDone(item));

            Label titleLbl = new Label(item.getTitle());
            titleLbl.getStyleClass().add("type-14");
            titleLbl.setWrapText(true);
            titleLbl.setStyle(item.isDone()
                    ? "-fx-font-weight: bold; -fx-opacity: 0.56;"
                    : "-fx-font-weight: bold;");

            Chip categoryChip = new Chip(item.getCategoryLabel(), null, null);
            HBox metaRow = new HBox(6, categoryChip);
            metaRow.setAlignment(Pos.CENTER_LEFT);

            if (item.getPriority() == StudyPriority.HIGH && !item.isDone()) {
                metaRow.getChildren().add(new Chip("High", "chip-amber", null));
            }
            if (!item.getSourceModule().isBlank()) {
                metaRow.getChildren().add(new Chip("from " + item.getSourceModule(), "chip-blue", null));
            }

            Label sprintsLbl = new Label(item.formatProgressSummary());
            sprintsLbl.getStyleClass().addAll("type-12", "text-muted");
            metaRow.getChildren().add(sprintsLbl);

            VBox centerCol = new VBox(5, titleLbl, metaRow);
            centerCol.setMinWidth(0);
            HBox.setHgrow(centerCol, Priority.ALWAYS);

            Button focusBtn = new Button(isFocused ? "Focused" : "Focus");
            focusBtn.getStyleClass().addAll("chip-btn", "type-12");
            if (isFocused) {
                focusBtn.getStyleClass().add("chip-primary");
            }
            focusBtn.setDisable(item.isDone());
            focusBtn.setMinWidth(Region.USE_PREF_SIZE);
            focusBtn.setOnAction(e -> selectForFocus(item));

            IconButton deleteBtn = new IconButton(SvgIcons.Icon.TRASH, "Delete task", "Remove task");
            deleteBtn.setMinWidth(Region.USE_PREF_SIZE);
            deleteBtn.setOnAction(e -> deleteTask(item));

            HBox row = new HBox(10, doneBtn, centerCol, focusBtn, deleteBtn);
            row.setAlignment(Pos.CENTER_LEFT);
            row.getStyleClass().add("ingredient-card");
            if (isFocused && !item.isDone()) {
                row.getStyleClass().add("study-task-focused");
            }
            row.prefWidthProperty().bind(listView.widthProperty().subtract(36));

            setGraphic(row);
            setText(null);
        }
    }
}
