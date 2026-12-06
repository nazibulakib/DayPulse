package com.daypulse.module;

import com.daypulse.app.AppContext;
import com.daypulse.core.DayPulseEvent;
import com.daypulse.core.DayPulseModule;
import com.daypulse.core.DigestSection;
import com.daypulse.core.Settings;
import com.daypulse.core.ThemeMode;
import com.daypulse.util.TimeUtil;
import com.daypulse.util.VaultException;
import com.daypulse.vitality.Beverage;
import com.daypulse.vitality.CaffeineModel;
import com.daypulse.vitality.DrinkLog;
import com.daypulse.vitality.FocusPhase;
import com.daypulse.vitality.FocusTimer;
import com.daypulse.vitality.SleepVerdict;
import com.daypulse.weather.CommuteAdvice;
import com.daypulse.weather.WeatherSnapshot;
import com.daypulse.sound.MoodProfile;
import com.daypulse.ui.CaffeineWaveCanvas;
import com.daypulse.ui.Card;
import com.daypulse.ui.Chip;
import com.daypulse.ui.FocusRingCanvas;
import com.daypulse.ui.FrameClock;
import com.daypulse.ui.Motion;
import com.daypulse.ui.MotionTokens;
import com.daypulse.ui.controls.ModernComboBox;
import com.daypulse.ui.controls.ModernSlider;
import com.daypulse.ui.controls.SegmentedControl;
import com.daypulse.ui.controls.SvgIcons;
import com.daypulse.ui.controls.ToggleSwitch;
import com.daypulse.web.HtmlEscape;
import javafx.animation.Animation;
import javafx.application.Platform;
import javafx.collections.FXCollections;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.media.AudioClip;
import javafx.scene.paint.Color;

import java.net.URL;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Vitality &amp; Focus workspace: caffeine pharmacokinetics wave with bedtime sleep-safety
 * projection, "If I have another" preview, editable beverage catalog, and Deep Focus ring.
 */
public class VitalityModule extends DayPulseModule {

    private static final Logger LOG = Logger.getLogger(VitalityModule.class.getName());

    private final AppContext context;
    private final FocusTimer focusTimer;
    private final CaffeineWaveCanvas waveCanvas = new CaffeineWaveCanvas();
    private final FocusRingCanvas focusRing = new FocusRingCanvas();

    private final List<DrinkLog> todayLogs = new ArrayList<>();
    private LocalDate loadedDate;
    private final FrameClock.FrameListener timerFrameListener = this::onFocusTimerFrame;
    private boolean tickerActive = false;
    private double focusTickAccum = 0.0;
    private AudioClip chimeClip;

    private ComboBox<Beverage> beverageCombo;
    private TextField mgField;
    private ComboBox<String> timeOptionCombo;
    private ModernSlider sleepThresholdSlider;
    private long lastRenderedSleepThreshold = -1L;
    private Label sleepThresholdValueLabel;
    private ModernSlider halfLifeSlider;
    private Label halfLifeValueLabel;
    private boolean updatingHalfLifeUi = false;
    private ToggleSwitch whatIfCheck;

    private Label activeMgLabel;
    private double lastDisplayedActiveMg = 0.0;
    private boolean activeMgPrimed = false;
    private Animation activeMgCountUp;
    private boolean drinksFirstStaggered = false;
    private Label todayTotalLabel;
    private Chip guidelineChip;
    private Label bedtimeProjectionLabel;
    private Chip sleepVerdictChip;
    private Label daylightAnchorLabel;
    private FlowPane loggedDrinksPane;

    private SegmentedControl<Integer> sprintModeSegment;
    private Button startPauseBtn;
    private Button resetTimerBtn;
    private Button skipBreakBtn;
    private Label breakReminderLabel;
    private Label outdoorSlotSuggestionLabel;
    private ToggleSwitch playFocusMusicCheck;
    private ComboBox<String> focusRadioChoiceCombo;
    private ToggleSwitch lowerBreakMusicCheck;

    private int focusMinutesToday = 0;

    public VitalityModule(AppContext context) {
        super(
                "vitality",
                "Vitality & Focus",
                "Caffeine decay curve, sleep-safety preview, and deep focus sprints",
                "chip-violet");
        this.context = context;
        this.focusTimer = new FocusTimer(context.getClock());

        context.getEventBus().subscribe(DayPulseEvent.SettingsChanged.class,
                e -> Platform.runLater(this::refreshAll));
        context.getEventBus().subscribe(DayPulseEvent.WeatherUpdated.class,
                e -> Platform.runLater(this::refreshAll));
        context.getEventBus().subscribe(DayPulseEvent.DemoOverridesChanged.class,
                e -> Platform.runLater(this::refreshAll));
    }

    @Override
    public Node createIcon() {
        return SvgIcons.sized(SvgIcons.Icon.ACTIVITY, 20);
    }

    @Override
    protected Node buildView() {
        loadChimeClip();
        ensureTodayLogsLoaded();

        VBox content = new VBox(12);
        content.setMaxWidth(1080);
        content.setPadding(new Insets(2, 0, 8, 0));

        HBox columns = new HBox(16, buildCaffeineSection(), buildFocusCard());
        columns.setAlignment(Pos.TOP_LEFT);

        content.getChildren().add(columns);

        StackPane wrapper = new StackPane(content);
        wrapper.setAlignment(Pos.TOP_CENTER);
        return wrapper;
    }

    @Override
    public void onShow() {
        ensureTodayLogsLoaded();
        refreshTimeOptions();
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
        ensureTodayLogsLoaded();
        Settings settings = context.getSettings();
        ZonedDateTime cityNow = TimeUtil.nowInZone(context.getClock(), settings.city().zoneId());
        LocalDateTime bedtime = CaffeineModel.effectiveBedtime(cityNow.toLocalDate(), settings.bedtime());
        double threshold = sleepThresholdSlider != null
                ? sleepThresholdSlider.getValue()
                : CaffeineModel.DEFAULT_SLEEP_THRESHOLD_MG;
        double bedtimeMg = context.getCaffeineModel().concentrationAt(
                todayLogs, bedtime, settings.caffeineHalfLifeHours());
        SleepVerdict verdict = SleepVerdict.evaluate(bedtimeMg, threshold);
        double totalMg = context.getCaffeineModel().totalIntakeMg(todayLogs);

        String plain = String.format(Locale.ROOT,
                "Intake %.0f mg · At bedtime %.0f mg (%s) · %d focus min",
                totalMg, bedtimeMg, verdict.getLabel(), focusMinutesToday);
        String html = "<p>Total caffeine today: <strong>" + Math.round(totalMg) + " mg</strong>"
                + " &middot; Estimated at bedtime: <strong>" + Math.round(bedtimeMg) + " mg ("
                + HtmlEscape.escape(verdict.getLabel()) + ")</strong></p>"
                + "<p>Deep focus completed today: <strong>" + focusMinutesToday + " min</strong></p>"
                + "<p style=\"opacity:0.75;font-size:12px;\">Educational estimate only, not medical advice.</p>";
        return new DigestSection("vitality", "Vitality & Focus", "#A78BFA", html, plain, 4);
    }

    private VBox buildCaffeineSection() {
        VBox col = new VBox(12);
        HBox.setHgrow(col, Priority.ALWAYS);
        col.setMaxWidth(Double.MAX_VALUE);

        Card summaryCard = buildLoggerAndSummaryCard();
        Card waveCard = buildWaveCard();

        col.getChildren().addAll(summaryCard, waveCard);
        return col;
    }

    private Card buildLoggerAndSummaryCard() {
        Card card = new Card(10);

        HBox topRow = new HBox(12);
        topRow.setAlignment(Pos.CENTER_LEFT);
        VBox activeBox = new VBox(2);
        Label activeTitle = new Label("Active Caffeine Estimate");
        activeTitle.getStyleClass().addAll("type-12", "text-muted");
        activeMgLabel = new Label("0 mg");
        activeMgLabel.getStyleClass().addAll("font-serif", "type-44");
        activeBox.getChildren().addAll(activeTitle, activeMgLabel);

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        VBox verdictBox = new VBox(6);
        verdictBox.setAlignment(Pos.CENTER_RIGHT);
        sleepVerdictChip = new Chip("Sleep: Great", "chip-mint", Color.web("#6EE7B7"));
        bedtimeProjectionLabel = new Label("At bedtime: 0 mg");
        bedtimeProjectionLabel.getStyleClass().addAll("type-12", "text-muted");
        verdictBox.getChildren().addAll(sleepVerdictChip, bedtimeProjectionLabel);

        topRow.getChildren().addAll(activeBox, spacer, verdictBox);

        HBox guidelineRow = new HBox(10);
        guidelineRow.setAlignment(Pos.CENTER_LEFT);
        todayTotalLabel = new Label("Today: 0 / 400 mg");
        todayTotalLabel.getStyleClass().addAll("type-12", "text-muted");
        guidelineChip = new Chip("Within 400 mg/day adult guideline", "chip-mint", null);
        guidelineRow.getChildren().addAll(todayTotalLabel, guidelineChip);

        // Log Drink row
        List<Beverage> catalog = context.getBeverageCatalog().loadCatalog();
        beverageCombo = new ModernComboBox<>(FXCollections.observableArrayList(catalog));
        beverageCombo.setPrefWidth(180);
        beverageCombo.setMinWidth(140);
        beverageCombo.setValue(catalog.get(0));

        mgField = new TextField(String.valueOf(Math.round(catalog.get(0).getDefaultCaffeineMg())));
        mgField.getStyleClass().add("dp-field");
        mgField.setPrefWidth(70);
        mgField.setPromptText("mg");

        beverageCombo.setOnAction(e -> {
            Beverage selected = beverageCombo.getValue();
            if (selected != null) {
                mgField.setText(String.valueOf(Math.round(selected.getDefaultCaffeineMg())));
                if (whatIfCheck.isSelected()) {
                    refreshCurve(false);
                }
            }
        });

        timeOptionCombo = new ModernComboBox<>();
        timeOptionCombo.setPrefWidth(110);
        timeOptionCombo.setMinWidth(95);
        refreshTimeOptions();

        Button logBtn = new Button("Log Drink");
        logBtn.getStyleClass().add("dp-primary-btn");
        logBtn.setMinWidth(Region.USE_PREF_SIZE);
        logBtn.setOnAction(e -> handleLogDrink());
        MotionTokens.installPressScale(logBtn, () -> context.getMotionSettings().isReduceMotion());

        Label mgSuffix = new Label("mg");
        mgSuffix.setMinWidth(Region.USE_PREF_SIZE);
        HBox logRow = new HBox(8, beverageCombo, mgField, mgSuffix, timeOptionCombo, logBtn);
        logRow.setAlignment(Pos.CENTER_LEFT);

        whatIfCheck = new ToggleSwitch("Preview \"If I have another\" right now (dashed curve)");
        whatIfCheck.setAccentTone(ModernSlider.AccentTone.BLUE);
        whatIfCheck.setOnAction(e -> refreshCurve(false));

        loggedDrinksPane = new FlowPane(8, 6);

        Label disclaimer = new Label(
                "Educational estimate, not medical advice. Absorption simplified as instant; "
                        + "400 mg/day is a commonly cited guideline for healthy adults.");
        disclaimer.getStyleClass().addAll("type-12", "text-subtle");
        disclaimer.setWrapText(true);
        disclaimer.setMinHeight(Region.USE_PREF_SIZE);

        card.getChildren().addAll(
                topRow, guidelineRow, logRow, whatIfCheck, loggedDrinksPane, disclaimer);
        return card;
    }

    private Card buildWaveCard() {
        Card card = new Card(10);

        HBox header = new HBox(12);
        header.setAlignment(Pos.CENTER_LEFT);
        Label title = new Label("24-Hour Caffeine Curve");
        title.getStyleClass().add("type-16");
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        daylightAnchorLabel = new Label("Daylight: 06:00 – 18:00");
        daylightAnchorLabel.getStyleClass().addAll("type-12", "text-muted");
        header.getChildren().addAll(title, spacer, daylightAnchorLabel);

        sleepThresholdSlider = new ModernSlider(25, 100, CaffeineModel.DEFAULT_SLEEP_THRESHOLD_MG);
        sleepThresholdSlider.setAccentTone(ModernSlider.AccentTone.BLUE);
        sleepThresholdSlider.setMajorTickUnit(25);
        sleepThresholdSlider.setValueSuffix(" mg");
        sleepThresholdSlider.setAccessibleText("Bedtime sleep threshold in milligrams");
        sleepThresholdSlider.setPrefWidth(130);
        sleepThresholdValueLabel = new Label("50 mg threshold");
        sleepThresholdValueLabel.getStyleClass().addAll("type-12", "text-muted");
        sleepThresholdValueLabel.setMinWidth(Region.USE_PREF_SIZE);
        sleepThresholdSlider.valueProperty().addListener((o, ov, nv) -> {
            long rounded = Math.round(nv.doubleValue() / 5.0) * 5;
            if (rounded != lastRenderedSleepThreshold) {
                lastRenderedSleepThreshold = rounded;
                sleepThresholdValueLabel.setText(rounded + " mg threshold");
                refreshCurve(false);
            }
        });

        double initHalfLife = context.getSettings().caffeineHalfLifeHours();
        halfLifeSlider = new ModernSlider(3.0, 8.0, initHalfLife);
        halfLifeSlider.setAccentTone(ModernSlider.AccentTone.VIOLET);
        halfLifeSlider.setMajorTickUnit(1.0);
        halfLifeSlider.setMinorTickCount(1);
        halfLifeSlider.setSnapToTicks(true);
        halfLifeSlider.setValueSuffix(" h");
        halfLifeSlider.setAccessibleText("Caffeine half-life in hours");
        halfLifeSlider.setPrefWidth(120);
        halfLifeValueLabel = new Label(String.format(Locale.ROOT, "%.1f h half-life", initHalfLife));
        halfLifeValueLabel.getStyleClass().addAll("type-12", "text-muted");
        halfLifeValueLabel.setMinWidth(Region.USE_PREF_SIZE);
        halfLifeSlider.valueProperty().addListener((o, ov, nv) -> {
            if (updatingHalfLifeUi) {
                return;
            }
            double rounded = Math.round(nv.doubleValue() * 2.0) / 2.0;
            halfLifeValueLabel.setText(String.format(Locale.ROOT, "%.1f h half-life", rounded));
            if (Math.abs(context.getSettings().caffeineHalfLifeHours() - rounded) > 0.01) {
                context.updateSettings(context.getSettings().withCaffeineHalfLifeHours(rounded));
            }
        });

        FlowPane controls = new FlowPane(10, 6,
                new Label("Sleep threshold:"), sleepThresholdSlider, sleepThresholdValueLabel,
                new Label("Half-life:"), halfLifeSlider, halfLifeValueLabel);
        controls.setAlignment(Pos.CENTER_LEFT);

        card.getChildren().addAll(header, waveCanvas, controls);
        return card;
    }

    private Card buildFocusCard() {
        Card card = new Card(10);
        card.setPrefWidth(390);
        card.setMinWidth(350);

        HBox header = new HBox(10);
        header.setAlignment(Pos.CENTER_LEFT);
        Label title = new Label("Deep Focus");
        title.getStyleClass().add("type-20");
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        sprintModeSegment = new SegmentedControl<>(List.of(
                new SegmentedControl.Segment<>(25, "25m"),
                new SegmentedControl.Segment<>(50, "50m")
        ));
        sprintModeSegment.setAccentTone(ModernSlider.AccentTone.BLUE);
        sprintModeSegment.setSelectedValue(25);
        sprintModeSegment.selectedValueProperty().addListener((o, ov, nv) -> {
            if (nv != null) {
                selectSprintDuration(nv);
            }
        });

        header.getChildren().addAll(title, spacer, sprintModeSegment);

        StackPane ringHolder = new StackPane(focusRing);
        ringHolder.setAlignment(Pos.CENTER);
        ringHolder.setPadding(new Insets(2, 0, 2, 0));

        startPauseBtn = new Button("Start Sprint");
        startPauseBtn.getStyleClass().add("dp-primary-btn");
        startPauseBtn.setMinWidth(Region.USE_PREF_SIZE);
        startPauseBtn.setOnAction(e -> toggleFocusTimer());
        MotionTokens.installPressScale(startPauseBtn, () -> context.getMotionSettings().isReduceMotion());

        resetTimerBtn = new Button("Reset");
        resetTimerBtn.getStyleClass().add("dp-secondary-btn");
        resetTimerBtn.setMinWidth(Region.USE_PREF_SIZE);
        resetTimerBtn.setOnAction(e -> {
            focusTimer.reset();
            context.getPlayerEngine().setSustainedAttenuation(1.0);
            updateFocusUi();
        });

        skipBreakBtn = new Button("Skip Break");
        skipBreakBtn.getStyleClass().add("dp-secondary-btn");
        skipBreakBtn.setMinWidth(Region.USE_PREF_SIZE);
        skipBreakBtn.setVisible(false);
        skipBreakBtn.setManaged(false);
        skipBreakBtn.setOnAction(e -> {
            focusTimer.reset();
            context.getPlayerEngine().setSustainedAttenuation(1.0);
            updateFocusUi();
        });

        HBox btnRow = new HBox(10, startPauseBtn, resetTimerBtn, skipBreakBtn);
        btnRow.setAlignment(Pos.CENTER);

        breakReminderLabel = new Label("");
        breakReminderLabel.getStyleClass().addAll("type-12", "text-muted");
        breakReminderLabel.setWrapText(true);
        breakReminderLabel.setMinHeight(Region.USE_PREF_SIZE);
        breakReminderLabel.setVisible(false);
        breakReminderLabel.setManaged(false);

        outdoorSlotSuggestionLabel = new Label("Morning Pulse tip: run a sprint before your best outdoor window.");
        outdoorSlotSuggestionLabel.getStyleClass().addAll("type-12", "text-muted");
        outdoorSlotSuggestionLabel.setWrapText(true);
        outdoorSlotSuggestionLabel.setMinHeight(Region.USE_PREF_SIZE);

        playFocusMusicCheck = new ToggleSwitch("Play focus radio when sprint starts");
        playFocusMusicCheck.setAccentTone(ModernSlider.AccentTone.ROSE);
        focusRadioChoiceCombo = new ModernComboBox<>(FXCollections.observableArrayList(
                "Mood Match (Focus)", "Preset 1", "Preset 2", "Preset 3", "Preset 4", "Preset 5", "Preset 6"));
        focusRadioChoiceCombo.setMinWidth(Region.USE_PREF_SIZE);
        focusRadioChoiceCombo.setMaxWidth(Double.MAX_VALUE);
        focusRadioChoiceCombo.setValue("Mood Match (Focus)");
        focusRadioChoiceCombo.setAccessibleText("Focus sprint radio source");
        VBox focusRadioRow = new VBox(6, playFocusMusicCheck, focusRadioChoiceCombo);

        lowerBreakMusicCheck = new ToggleSwitch("Lower radio volume during breaks");
        lowerBreakMusicCheck.setAccentTone(ModernSlider.AccentTone.MINT);
        lowerBreakMusicCheck.setSelected(true);
        lowerBreakMusicCheck.selectedProperty().addListener((o, ov, selected) -> {
            if (focusTimer.getPhase().isBreak()) {
                context.getPlayerEngine().setSustainedAttenuation(selected ? 0.45 : 1.0);
            }
        });

        card.getChildren().addAll(
                header,
                ringHolder,
                btnRow,
                breakReminderLabel,
                outdoorSlotSuggestionLabel,
                focusRadioRow,
                lowerBreakMusicCheck);
        return card;
    }

    private void handleLogDrink() {
        ensureTodayLogsLoaded();
        Beverage selected = beverageCombo.getValue();
        if (selected == null) {
            return;
        }
        double mg = parseMg(mgField.getText(), selected.getDefaultCaffeineMg());
        Beverage customized = selected.withCaffeineMg(mg);

        ZonedDateTime cityNow = TimeUtil.nowInZone(context.getClock(), context.getSettings().city().zoneId());
        LocalDateTime consumedAt = resolveConsumedAt(cityNow, timeOptionCombo.getValue());

        DrinkLog entry = new DrinkLog(
                UUID.randomUUID().toString(),
                customized.getName(),
                customized.getCategory(),
                mg,
                consumedAt);
        todayLogs.add(entry);
        persistDrinkLogs(cityNow.toLocalDate());

        context.getEventBus().publish(new DayPulseEvent.DrinkLogged(
                context.getClock().instant(),
                entry.beverageName(),
                entry.caffeineMg()));
        refreshAll();
    }

    private void removeDrink(DrinkLog target) {
        todayLogs.remove(target);
        LocalDate cityDate = TimeUtil.todayInZone(context.getClock(), context.getSettings().city().zoneId());
        persistDrinkLogs(cityDate);
        refreshAll();
    }

    private void refreshAll() {
        if (activeMgLabel == null) {
            return;
        }
        refreshCurve(true);
        refreshLoggedDrinkChips();
        updateFocusUi();
        updateOutdoorSuggestion();
    }

    private void refreshCurve(boolean animate) {
        Settings settings = context.getSettings();
        ZonedDateTime cityNow = TimeUtil.nowInZone(context.getClock(), settings.city().zoneId());
        LocalDate today = cityNow.toLocalDate();
        LocalDateTime nowDt = cityNow.toLocalDateTime();
        LocalDateTime dayStart = today.atStartOfDay();
        LocalDateTime bedtime = CaffeineModel.effectiveBedtime(today, settings.bedtime());
        double halfLife = settings.caffeineHalfLifeHours();
        if (halfLifeSlider != null && Math.abs(halfLifeSlider.getValue() - halfLife) > 0.05) {
            updatingHalfLifeUi = true;
            halfLifeSlider.setValue(halfLife);
            halfLifeValueLabel.setText(String.format(Locale.ROOT, "%.1f h half-life", halfLife));
            updatingHalfLifeUi = false;
        }
        double threshold = Math.round(sleepThresholdSlider.getValue() / 5.0) * 5.0;

        DrinkLog hypothetical = null;
        if (whatIfCheck.isSelected() && beverageCombo.getValue() != null) {
            Beverage sel = beverageCombo.getValue();
            double mg = parseMg(mgField.getText(), sel.getDefaultCaffeineMg());
            hypothetical = new DrinkLog("what-if", sel.getName(), sel.getCategory(), mg, nowDt);
        }

        CaffeineModel model = context.getCaffeineModel();
        double activeNow = model.concentrationAt(todayLogs, nowDt, halfLife);
        double totalToday = model.totalIntakeMg(todayLogs);
        double atBedtime = model.concentrationWithHypothetical(todayLogs, hypothetical, bedtime, halfLife);

        if (activeMgCountUp != null) {
            activeMgCountUp.stop();
        }
        boolean reduce = context.getMotionSettings().isReduceMotion() || Motion.isReduceMotion();
        if (!animate || !activeMgPrimed || reduce) {
            activeMgLabel.setText(Math.round(activeNow) + " mg");
        } else {
            double fromMg = lastDisplayedActiveMg;
            activeMgCountUp = Motion.countUp(
                    fromMg, activeNow, Motion.BASE,
                    val -> activeMgLabel.setText(Math.round(val) + " mg"));
        }
        lastDisplayedActiveMg = activeNow;
        activeMgPrimed = true;
        todayTotalLabel.setText(String.format(Locale.ROOT, "Today: %.0f / 400 mg", totalToday));
        boolean overGuideline = totalToday > CaffeineModel.DAILY_GUIDELINE_MG;
        guidelineChip.getStyleClass().removeAll("chip-mint", "chip-coral");
        guidelineChip.getStyleClass().add(overGuideline ? "chip-coral" : "chip-mint");
        guidelineChip.setText(overGuideline
                ? "Above 400 mg/day guideline"
                : "Within 400 mg/day adult guideline");

        SleepVerdict verdict = SleepVerdict.evaluate(atBedtime, threshold);
        sleepVerdictChip.getStyleClass().removeAll("chip-mint", "chip-amber", "chip-coral");
        sleepVerdictChip.getStyleClass().add(verdict.getChipClass());
        sleepVerdictChip.setText("Sleep: " + verdict.getLabel());
        sleepVerdictChip.setDotColor(Color.web(verdict.getColorHex()));

        boolean use24h = settings.timeFormat().is24Hour();
        String bedStr = TimeUtil.formatTime(settings.bedtime(), use24h);
        bedtimeProjectionLabel.setText(String.format(Locale.ROOT, "At %s (%s): %.0f mg%s",
                bedStr,
                String.format(Locale.ROOT, "%.1fh half-life", halfLife),
                atBedtime,
                hypothetical != null ? " (with +1)" : ""));

        LocalTime sunrise = context.getLatestSunrise() != null ? context.getLatestSunrise() : LocalTime.of(6, 0);
        LocalTime sunset = context.getLatestSunset() != null ? context.getLatestSunset() : LocalTime.of(18, 0);
        daylightAnchorLabel.setText("Daylight: " + TimeUtil.formatTime(sunrise, use24h)
                + " – " + TimeUtil.formatTime(sunset, use24h));

        LocalDateTime chartEnd = bedtime.isAfter(dayStart.plusHours(24))
                ? bedtime.plusMinutes(30)
                : dayStart.plusHours(24);
        int quarterHours = (int) Math.max(96, java.time.Duration.between(dayStart, chartEnd).toMinutes() / 15);
        List<CaffeineModel.CurvePoint> points = new ArrayList<>(quarterHours + 1);
        for (int i = 0; i <= quarterHours; i++) {
            LocalDateTime t = dayStart.plusMinutes(i * 15L);
            double base = model.concentrationAt(todayLogs, t, halfLife);
            double withIf = hypothetical != null
                    ? base + model.concentrationAt(List.of(hypothetical), t, halfLife)
                    : base;
            points.add(new CaffeineModel.CurvePoint(t, base, withIf));
        }

        ThemeMode theme = context.resolveActiveThemeMode();
        waveCanvas.setWaveData(
                points, dayStart, nowDt, bedtime, sunrise, sunset,
                threshold, whatIfCheck.isSelected(), use24h, theme,
                animate, context.getMotionSettings().isReduceMotion());
    }

    private void refreshLoggedDrinkChips() {
        loggedDrinksPane.getChildren().clear();
        boolean use24h = context.getSettings().timeFormat().is24Hour();
        for (DrinkLog log : todayLogs) {
            String text = log.beverageName() + " (" + Math.round(log.caffeineMg()) + "mg · "
                    + TimeUtil.formatTime(log.consumedAt().toLocalTime(), use24h) + ")  ×";
            Button chipBtn = new Button(text);
            chipBtn.getStyleClass().addAll("chip-btn", "type-12");
            chipBtn.setAccessibleText("Remove " + log.beverageName());
            chipBtn.setOnAction(e -> removeDrink(log));
            loggedDrinksPane.getChildren().add(chipBtn);
        }
        if (!drinksFirstStaggered && !loggedDrinksPane.getChildren().isEmpty()
                && !context.getMotionSettings().isReduceMotion()) {
            drinksFirstStaggered = true;
            Motion.stagger(loggedDrinksPane.getChildren(), 0.0, 6.0, Motion.FAST);
        }
    }

    private void updateOutdoorSuggestion() {
        WeatherSnapshot snap = context.getLatestWeatherSnapshot();
        if (snap == null || snap.next24Hours().isEmpty()) {
            return;
        }
        CommuteAdvice advice = context.getCommuteAdvisor().advise(snap, context.getSettings().temperatureUnit());
        boolean use24h = context.getSettings().timeFormat().is24Hour();
        String start = TimeUtil.formatTime(advice.bestWindow().start().toLocalTime(), use24h);
        String end = TimeUtil.formatTime(advice.bestWindow().end().toLocalTime(), use24h);
        outdoorSlotSuggestionLabel.setText("Best outdoor window today: " + start + " – " + end
                + " — plan a sprint before stepping out.");
    }

    private void selectSprintDuration(int minutes) {
        if (focusTimer.getPhase() == FocusPhase.IDLE) {
            focusTimer.configureSprintMinutes(minutes);
            updateFocusUi();
        }
    }

    private void toggleFocusTimer() {
        if (focusTimer.getPhase() == FocusPhase.IDLE) {
            int mins = sprintModeSegment != null && sprintModeSegment.getSelectedValue() != null
                    ? sprintModeSegment.getSelectedValue()
                    : 25;
            focusTimer.startSprint(mins);
            context.getPlayerEngine().setSustainedAttenuation(1.0);
            if (playFocusMusicCheck.isSelected()) {
                String choice = focusRadioChoiceCombo != null ? focusRadioChoiceCombo.getValue() : "";
                int presetSlot = choice != null && choice.startsWith("Preset ")
                        ? Integer.parseInt(choice.substring("Preset ".length()).trim())
                        : 0;
                context.getEventBus().publish(new DayPulseEvent.MoodSoundtrackRequested(
                        context.getClock().instant(),
                        new MoodProfile("focus", "Focus Flow", "Matched ambient/lofi radio for focus sprints"),
                        false,
                        presetSlot));
            }
            breakReminderLabel.setVisible(false);
            breakReminderLabel.setManaged(false);
            startTickerIfNeeded();
        } else if (focusTimer.isRunning()) {
            focusTimer.pause();
            stopTicker();
        } else {
            focusTimer.resume();
            startTickerIfNeeded();
        }
        updateFocusUi();
    }

    private void startTickerIfNeeded() {
        if (focusTimer.isRunning() && focusTimer.getPhase() != FocusPhase.IDLE && !tickerActive) {
            tickerActive = true;
            focusTickAccum = 0.0;
            FrameClock.getInstance().register(timerFrameListener);
        }
    }

    private void stopTicker() {
        if (tickerActive) {
            tickerActive = false;
            FrameClock.getInstance().unregister(timerFrameListener);
        }
    }

    private void onFocusTimerFrame(double dtSeconds, long nowNanos) {
        if (!focusTimer.isRunning() || focusTimer.getPhase() == FocusPhase.IDLE) {
            stopTicker();
            return;
        }
        focusTickAccum += dtSeconds;
        if (focusTickAccum >= 0.25) {
            focusTickAccum = 0.0;
            handleTick();
        }
    }

    private void handleTick() {
        Optional<FocusTimer.CompletedEvent> completed = focusTimer.tick();
        if (completed.isPresent()) {
            FocusTimer.CompletedEvent ev = completed.get();
            playCompletionChime();
            context.getPlayerEngine().duck(0.35, 2200);
            if (ev.completedPhase() == FocusPhase.FOCUS) {
                focusMinutesToday += ev.durationMinutes();
                context.getPlayerEngine().setSustainedAttenuation(lowerBreakMusicCheck.isSelected() ? 0.45 : 1.0);
                context.getEventBus().publish(new DayPulseEvent.FocusSessionCompleted(
                        context.getClock().instant(),
                        ev.durationMinutes(),
                        ev.durationMinutes() + "m sprint"));
                breakReminderLabel.setText("Sprint complete! Rest your eyes during this break.");
                breakReminderLabel.setVisible(true);
                breakReminderLabel.setManaged(true);
            } else {
                context.getPlayerEngine().setSustainedAttenuation(1.0);
                breakReminderLabel.setText("Break finished — ready for your next sprint.");
                breakReminderLabel.setVisible(true);
                breakReminderLabel.setManaged(true);
            }
        }
        updateFocusUi();
    }

    private void updateFocusUi() {
        if (startPauseBtn == null) {
            return;
        }
        FocusPhase phase = focusTimer.getPhase();
        if (phase == FocusPhase.IDLE) {
            startPauseBtn.setText("Start Sprint");
        } else if (focusTimer.isRunning()) {
            startPauseBtn.setText("Pause");
        } else {
            startPauseBtn.setText("Resume");
        }
        boolean onBreak = phase.isBreak();
        skipBreakBtn.setVisible(onBreak);
        skipBreakBtn.setManaged(onBreak);
        if (sprintModeSegment != null) {
            sprintModeSegment.setDisable(phase != FocusPhase.IDLE);
        }

        focusRing.update(
                focusTimer.progressFraction(),
                focusTimer.formattedRemaining(),
                phase,
                focusTimer.isRunning(),
                context.getMotionSettings().isReduceMotion(),
                context.resolveActiveThemeMode());
    }

    private void refreshTimeOptions() {
        if (timeOptionCombo == null) {
            return;
        }
        ZonedDateTime cityNow = TimeUtil.nowInZone(context.getClock(), context.getSettings().city().zoneId());
        boolean use24h = context.getSettings().timeFormat().is24Hour();
        List<String> options = new ArrayList<>();
        options.add("Now");
        LocalTime cursor = LocalTime.of(5, 0);
        LocalTime nowTime = cityNow.toLocalTime();
        while (!cursor.isAfter(nowTime)) {
            options.add(TimeUtil.formatTime(cursor, use24h));
            if (cursor.isAfter(LocalTime.of(23, 29))) {
                break;
            }
            cursor = cursor.plusMinutes(30);
        }
        timeOptionCombo.setItems(FXCollections.observableArrayList(options));
        timeOptionCombo.setValue("Now");
    }

    private LocalDateTime resolveConsumedAt(ZonedDateTime cityNow, String selection) {
        if (selection == null || "Now".equals(selection)) {
            return cityNow.toLocalDateTime();
        }
        boolean use24h = context.getSettings().timeFormat().is24Hour();
        LocalTime cursor = LocalTime.of(5, 0);
        while (!cursor.isAfter(cityNow.toLocalTime())) {
            if (selection.equals(TimeUtil.formatTime(cursor, use24h))) {
                return cityNow.toLocalDate().atTime(cursor);
            }
            if (cursor.isAfter(LocalTime.of(23, 29))) {
                break;
            }
            cursor = cursor.plusMinutes(30);
        }
        return cityNow.toLocalDateTime();
    }

    private void ensureTodayLogsLoaded() {
        LocalDate cityToday = TimeUtil.todayInZone(context.getClock(), context.getSettings().city().zoneId());
        if (!cityToday.equals(loadedDate)) {
            loadedDate = cityToday;
            todayLogs.clear();
            todayLogs.addAll(context.getVault().loadDrinkLogs(cityToday));
        }
    }

    private void persistDrinkLogs(LocalDate date) {
        try {
            context.getVault().saveDrinkLogs(date, todayLogs);
        } catch (VaultException ex) {
            LOG.log(Level.WARNING, "Unable to save drink logs", ex);
        }
    }

    private void loadChimeClip() {
        try {
            URL url = getClass().getResource("/audio/chime.wav");
            if (url != null) {
                chimeClip = new AudioClip(url.toExternalForm());
                chimeClip.setVolume(0.55);
            }
        } catch (Exception ex) {
            LOG.log(Level.FINE, "AudioClip unavailable on this environment", ex);
        }
    }

    private void playCompletionChime() {
        if (!context.getSettings().alertSoundEnabled() || chimeClip == null) {
            return;
        }
        try {
            chimeClip.play();
        } catch (Exception ex) {
            LOG.log(Level.FINE, "Could not play completion chime", ex);
        }
    }

    private static double parseMg(String raw, double fallback) {
        try {
            double parsed = Double.parseDouble(raw.trim());
            return Math.max(0.0, Math.min(1000.0, parsed));
        } catch (Exception ignored) {
            return fallback;
        }
    }
}
