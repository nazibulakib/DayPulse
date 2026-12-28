package com.daypulse.ui;

import com.daypulse.logic.AppContext;
import com.daypulse.model.CityLocation;
import com.daypulse.interfaces.DayPulseEvent;
import com.daypulse.abstracts.DayPulseModule;
import com.daypulse.model.DemoOverrides;
import com.daypulse.model.DigestSection;
import com.daypulse.model.Settings;
import com.daypulse.model.TemperatureUnit;
import com.daypulse.model.ThemeMode;
import com.daypulse.model.MoodProfile;
import com.daypulse.logic.CommuteAdvisor;
import com.daypulse.exception.NetworkUnavailableException;
import com.daypulse.exception.ParseFailedException;
import com.daypulse.logic.TimeUtil;
import com.daypulse.model.AqiCategory;
import com.daypulse.model.CommuteAdvice;
import com.daypulse.model.CommuteWindow;
import com.daypulse.model.HourlyPoint;
import com.daypulse.model.SkyState;
import com.daypulse.model.WeatherCondition;
import com.daypulse.model.WeatherSnapshot;
import com.daypulse.io.HtmlEscape;
import javafx.animation.Animation;
import javafx.animation.PauseTransition;
import javafx.application.Platform;
import javafx.collections.FXCollections;
import javafx.concurrent.Task;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TextField;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.util.Duration;

import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Morning Pulse workspace: live weather, PM2.5 / US AQI, 24-hour strip chart,
 * CommuteAdvisor best outdoor window, debounced city search, and mood soundtrack chip.
 */
public class MorningPulseModule extends DayPulseModule {

    private static final Logger LOG = Logger.getLogger(MorningPulseModule.class.getName());

    private final AppContext context;
    private final StripChart stripChart = new StripChart();
    private final PauseTransition searchDebounce = new PauseTransition(Duration.millis(300));

    private StackPane rootStack;
    private VBox contentColumn;
    private VBox loadingBox;
    private VBox errorBox;
    private StateBanner errorBanner;
    private Label errorMessageLabel;

    private TextField citySearchField;
    private ListView<CityLocation> searchDropdown;
    private Label updatedLabel;
    private Chip offlineBadge;
    private Chip demoBadge;

    private Label tempLabel;
    private double lastDisplayedTemp = Double.NaN;
    private Animation activeTempCountUp;
    private boolean readyCardsStaggered = false;
    private boolean gearChipsStaggered = false;
    private Label conditionLabel;
    private Chip skyPhaseChip;
    private Chip aqiChip;
    private Label pm25Label;
    private Label uvLabel;
    private Label sunTimesLabel;
    private Chip rainAlertChip;
    private Button moodChip;
    private MoodProfile currentMood = new MoodProfile("acoustic", "Acoustic / Upbeat", "Bright skies invite warm acoustic energy");

    private Label windowTimeLabel;
    private Chip windowScoreChip;
    private Label windowReasonLabel;
    private FlowPane gearChipsPane;
    private VBox alternativesBox;

    private WeatherSnapshot latestSnapshot;
    private CommuteAdvice latestAdvice;
    private CityLocation loadedCity;
    private boolean visible = false;
    private boolean pulseCredited = false;
    private boolean suppressSearchTrigger = false;

    private Task<WeatherSnapshot> activeWeatherTask;
    private Task<List<CityLocation>> activeSearchTask;

    public MorningPulseModule(AppContext context) {
        super(
                "morning-pulse",
                "Morning Pulse",
                "Weather, air quality, and best outdoor windows",
                "chip-amber");
        this.context = context;

        context.getEventBus().subscribe(DayPulseEvent.SettingsChanged.class,
                e -> Platform.runLater(() -> onSettingsChanged(e.settings())));
        context.getEventBus().subscribe(DayPulseEvent.DemoOverridesChanged.class,
                e -> Platform.runLater(this::renderCurrentState));
    }

    @Override
    public Node createIcon() {
        return SvgIcons.sized(SvgIcons.Icon.SUN, 20);
    }

    @Override
    protected Node buildView() {
        rootStack = new StackPane();
        rootStack.setAlignment(Pos.TOP_CENTER);

        VBox outer = new VBox(12);
        outer.setMaxWidth(1040);
        outer.setPadding(new Insets(2, 0, 8, 0));

        HBox toolbar = buildToolbar();
        loadingBox = buildLoadingView();
        errorBox = buildErrorView();
        contentColumn = buildDashboard();

        StackPane statePane = new StackPane(contentColumn, loadingBox, errorBox);
        VBox.setVgrow(statePane, Priority.ALWAYS);
        loadingBox.setVisible(false);
        loadingBox.setManaged(false);
        errorBox.setVisible(false);
        errorBox.setManaged(false);

        outer.getChildren().addAll(toolbar, statePane);

        searchDropdown = buildSearchDropdown();
        StackPane.setAlignment(searchDropdown, Pos.TOP_LEFT);
        StackPane.setMargin(searchDropdown, new Insets(44, 0, 0, 0));

        rootStack.getChildren().addAll(outer, searchDropdown);
        return rootStack;
    }

    @Override
    public void onShow() {
        visible = true;
        if (!pulseCredited && context.getSettings().onboardingCompleted()) {
            pulseCredited = true;
            context.getEventBus().publish(new DayPulseEvent.PulseViewed(
                    context.getClock().instant(),
                    context.getSettings().city().name()));
        }
        CityLocation currentCity = context.getSettings().city();
        if (latestSnapshot == null || !currentCity.equals(loadedCity)) {
            refresh();
        } else {
            renderCurrentState();
        }
    }

    public WeatherSnapshot getLatestEffectiveSnapshot() {
        if (latestSnapshot == null) {
            return null;
        }
        return applyDemoOverrides(latestSnapshot);
    }

    public CommuteAdvice getLatestAdvice() {
        return latestAdvice;
    }

    @Override
    public void onHide() {
        visible = false;
        searchDebounce.stop();
        hideSearchDropdown();
        cancelActiveTasks();
    }

    @Override
    public void refresh() {
        if (rootStack == null) {
            return;
        }
        cancelWeatherTask();

        CityLocation targetCity = context.getSettings().city();
        if (latestSnapshot == null || !targetCity.equals(loadedCity)) {
            showState(State.LOADING);
        }

        Task<WeatherSnapshot> task = new Task<>() {
            @Override
            protected WeatherSnapshot call() throws Exception {
                return context.getWeatherProvider().fetchSnapshot(targetCity);
            }
        };
        activeWeatherTask = task;

        task.setOnSucceeded(e -> {
            if (task != activeWeatherTask) {
                return;
            }
            WeatherSnapshot snapshot = task.getValue();
            this.latestSnapshot = snapshot;
            this.loadedCity = targetCity;
            context.setLatestWeatherSnapshot(snapshot);
            context.getEventBus().publish(new DayPulseEvent.WeatherUpdated(
                    context.getClock().instant(),
                    snapshot.city().name(),
                    snapshot.currentTempCelsius(),
                    snapshot.currentUsAqi(),
                    snapshot.sunrise(),
                    snapshot.sunset(),
                    snapshot.fromCache()));
            showState(State.READY);
            renderCurrentState();
        });

        task.setOnFailed(e -> {
            if (task != activeWeatherTask) {
                return;
            }
            Throwable err = task.getException();
            LOG.log(Level.INFO, "Weather fetch failed for " + targetCity.name(), err);
            if (latestSnapshot != null) {
                showState(State.READY);
                renderCurrentState();
                return;
            }
            String friendly = (err instanceof NetworkUnavailableException || err instanceof ParseFailedException)
                    ? err.getMessage()
                    : "Unable to load weather right now. Check your connection and try again.";
            errorMessageLabel.setText(friendly);
            if (errorBanner != null) {
                errorBanner.configure(
                        StateBanner.Kind.ERROR,
                        "Weather currently unavailable",
                        friendly,
                        "Try Again",
                        this::refresh,
                        ModernSlider.AccentTone.AMBER);
            }
            showState(State.ERROR);
        });

        Thread worker = new Thread(task, "daypulse-weather-fetch");
        worker.setDaemon(true);
        worker.start();
    }

    @Override
    public DigestSection toDigestSection() {
        if (latestSnapshot == null) {
            return super.toDigestSection();
        }
        WeatherSnapshot effective = applyDemoOverrides(latestSnapshot);
        TemperatureUnit unit = context.getSettings().temperatureUnit();
        String tempStr = Math.round(unit.formatValue(effective.currentTempCelsius())) + unit.getSymbol();
        String windowStr = latestAdvice != null
                ? formatWindowRange(latestAdvice.bestWindow())
                : "Pending";
        String plain = effective.city().name() + ": " + tempStr + " ("
                + effective.currentCondition().getLabel() + "), US AQI "
                + effective.currentUsAqi() + ". Best window: " + windowStr;
        String html = "<p><strong>" + HtmlEscape.escape(effective.city().name()) + "</strong> &mdash; "
                + HtmlEscape.escape(tempStr + " · " + effective.currentCondition().getLabel())
                + " · US AQI " + effective.currentUsAqi() + " (" + HtmlEscape.escape(effective.aqiCategory().getLabel()) + ")"
                + "</p><p>Best outdoor window: <strong>" + HtmlEscape.escape(windowStr) + "</strong>"
                + (latestAdvice != null ? " — " + HtmlEscape.escape(latestAdvice.summaryReason()) : "") + "</p>";
        return new DigestSection("morning-pulse", "Morning Pulse", "#FFB86B", html, plain, 1);
    }

    private HBox buildToolbar() {
        citySearchField = new TextField();
        citySearchField.setPromptText("Search any city (e.g. Dhaka, Tokyo, London)...");
        citySearchField.setAccessibleText("Search city");
        citySearchField.setPrefWidth(320);
        citySearchField.getStyleClass().add("dp-field");
        citySearchField.textProperty().addListener((obs, oldVal, newVal) -> {
            if (suppressSearchTrigger) {
                return;
            }
            scheduleCitySearch(newVal);
        });

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        offlineBadge = new Chip("Offline (cached)", "chip-coral", Color.web("#FF7A7A"));
        offlineBadge.setVisible(false);
        offlineBadge.setManaged(false);

        demoBadge = new Chip("Demo override", "chip-violet", null);
        demoBadge.setVisible(false);
        demoBadge.setManaged(false);

        updatedLabel = new Label("Waiting for forecast...");
        updatedLabel.getStyleClass().addAll("type-12", "text-muted");

        Button refreshBtn = new Button("Refresh");
        refreshBtn.setMinWidth(Region.USE_PREF_SIZE);
        refreshBtn.setAccessibleText("Refresh weather forecast");
        refreshBtn.getStyleClass().addAll("dp-secondary-btn", "type-12");
        refreshBtn.setOnAction(e -> refresh());
        MotionTokens.installPressScale(refreshBtn, () -> context.getMotionSettings().isReduceMotion());

        HBox bar = new HBox(10, citySearchField, spacer, demoBadge, offlineBadge, updatedLabel, refreshBtn);
        bar.setAlignment(Pos.CENTER_LEFT);
        return bar;
    }

    private VBox buildDashboard() {
        HBox topRow = new HBox(14, buildHeroCard(), buildCommuteCard());
        topRow.setAlignment(Pos.TOP_LEFT);

        Card chartCard = buildStripChartCard();

        VBox column = new VBox(12, topRow, chartCard);
        column.setFillWidth(true);
        return column;
    }

    private Card buildHeroCard() {
        Card hero = new Card(10);
        HBox.setHgrow(hero, Priority.ALWAYS);
        hero.setMaxWidth(Double.MAX_VALUE);

        HBox topChips = new HBox(8);
        topChips.setAlignment(Pos.CENTER_LEFT);
        skyPhaseChip = new Chip("Daylight", "chip-blue", null);
        aqiChip = new Chip("US AQI --", "chip-mint", Color.web("#6EE7B7"));
        rainAlertChip = new Chip("Rain watch", "chip-blue", null);
        skyPhaseChip.setMinWidth(Region.USE_PREF_SIZE);
        aqiChip.setMinWidth(Region.USE_PREF_SIZE);
        rainAlertChip.setMinWidth(Region.USE_PREF_SIZE);
        rainAlertChip.setVisible(false);
        rainAlertChip.setManaged(false);
        topChips.getChildren().addAll(skyPhaseChip, aqiChip, rainAlertChip);

        tempLabel = new Label("--°");
        tempLabel.getStyleClass().addAll("font-serif", "type-72");

        conditionLabel = new Label("Loading conditions...");
        conditionLabel.getStyleClass().addAll("type-20");

        HBox metricsRow = new HBox(16);
        metricsRow.setAlignment(Pos.CENTER_LEFT);
        pm25Label = new Label("PM2.5: -- µg/m³");
        pm25Label.getStyleClass().addAll("type-12", "text-muted");
        uvLabel = new Label("UV: --");
        uvLabel.getStyleClass().addAll("type-12", "text-muted");
        sunTimesLabel = new Label("Sun: -- / --");
        sunTimesLabel.getStyleClass().addAll("type-12", "text-muted");
        metricsRow.getChildren().addAll(pm25Label, uvLabel, sunTimesLabel);

        moodChip = new Button("Soundtrack mood: Acoustic / Upbeat");
        moodChip.setGraphic(SvgIcons.sized(SvgIcons.Icon.PLAY, 12));
        moodChip.setGraphicTextGap(6);
        moodChip.setTooltip(ModernTooltip.create("Open SoundPulse tuned to this weather mood"));
        moodChip.setMinWidth(Region.USE_PREF_SIZE);
        moodChip.getStyleClass().addAll("chip-btn", "chip-primary", "type-12");
        moodChip.setStyle("-fx-background-color: -dp-accent-soft; -fx-border-color: transparent; -fx-text-fill: -dp-accent-highlight;");
        moodChip.setOnAction(e -> context.getEventBus().publish(
                new DayPulseEvent.MoodSoundtrackRequested(context.getClock().instant(), currentMood, true)));
        MotionTokens.installPressScale(moodChip, () -> context.getMotionSettings().isReduceMotion());

        hero.getChildren().addAll(topChips, tempLabel, conditionLabel, metricsRow, moodChip);
        return hero;
    }

    private Card buildCommuteCard() {
        Card advisorCard = new Card(10);
        advisorCard.setPrefWidth(410);
        advisorCard.setMinWidth(330);

        HBox header = new HBox(10);
        header.setAlignment(Pos.CENTER_LEFT);
        Label heading = new Label("Best Outdoor Window");
        heading.getStyleClass().add("type-16");
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        windowScoreChip = new Chip("Score --", "chip-mint", null);
        windowScoreChip.setMinWidth(Region.USE_PREF_SIZE);
        header.getChildren().addAll(heading, spacer, windowScoreChip);

        windowTimeLabel = new Label("--");
        windowTimeLabel.getStyleClass().addAll("font-serif", "type-28");

        windowReasonLabel = new Label("Scanning next 24 hours...");
        windowReasonLabel.getStyleClass().addAll("type-14", "text-muted");
        windowReasonLabel.setWrapText(true);
        windowReasonLabel.setMinHeight(Region.USE_PREF_SIZE);

        Label gearHeading = new Label("Gear Advice");
        gearHeading.getStyleClass().addAll("type-12", "text-muted");
        gearChipsPane = new FlowPane(8, 6);

        Label altHeading = new Label("Other Good Windows");
        altHeading.getStyleClass().addAll("type-12", "text-muted");
        alternativesBox = new VBox(4);

        advisorCard.getChildren().addAll(
                header, windowTimeLabel, windowReasonLabel,
                gearHeading, gearChipsPane,
                altHeading, alternativesBox);
        return advisorCard;
    }

    private Card buildStripChartCard() {
        Card chartCard = new Card(8);

        HBox header = new HBox(14);
        header.setAlignment(Pos.CENTER_LEFT);
        Label title = new Label("Next 24 Hours");
        title.getStyleClass().add("type-16");
        title.setMinWidth(Region.USE_PREF_SIZE);
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        Label legend = new Label("Amber line: Temp   •   Blue bars: Rain %   •   Bottom band: US AQI");
        legend.getStyleClass().addAll("type-12", "text-muted");
        legend.setWrapText(true);
        legend.setMinHeight(Region.USE_PREF_SIZE);
        header.getChildren().addAll(title, spacer, legend);

        Label attribution = new Label("Weather & air-quality data by Open-Meteo.com (CC BY 4.0)");
        attribution.getStyleClass().addAll("type-12", "text-subtle");

        chartCard.getChildren().addAll(header, stripChart, attribution);
        return chartCard;
    }

    private VBox buildLoadingView() {
        Card card = new Card(14);
        StateBanner loadingBanner = new StateBanner(
                StateBanner.Kind.LOADING,
                "Fetching live forecast & air quality",
                "Connecting to Open-Meteo...",
                null,
                null,
                ModernSlider.AccentTone.AMBER);
        card.getChildren().addAll(
                loadingBanner,
                new Skeleton(280, 36),
                new Skeleton(520, 14),
                new Skeleton(440, 14),
                new Skeleton(760, 140));
        return new VBox(card);
    }

    private VBox buildErrorView() {
        Card card = new Card(14);
        errorMessageLabel = new Label("Unable to load weather right now.");
        errorBanner = new StateBanner(
                StateBanner.Kind.ERROR,
                "Weather currently unavailable",
                "Unable to load weather right now.",
                "Try Again",
                this::refresh,
                ModernSlider.AccentTone.AMBER);
        card.getChildren().add(errorBanner);
        return new VBox(card);
    }

    private ListView<CityLocation> buildSearchDropdown() {
        ListView<CityLocation> list = new ListView<>();
        list.setMaxWidth(360);
        list.setMaxHeight(220);
        list.setVisible(false);
        list.setManaged(false);
        list.getStyleClass().add("glass-pane");
        SmoothScroll.attachListView(list);
        list.setCellFactory(lv -> new ListCell<>() {
            @Override
            protected void updateItem(CityLocation item, boolean empty) {
                super.updateItem(item, empty);
                setText(empty || item == null ? null : item.displayLabel());
            }
        });
        list.setOnMouseClicked(e -> {
            CityLocation selected = list.getSelectionModel().getSelectedItem();
            if (selected != null) {
                chooseSearchedCity(selected);
            }
        });
        return list;
    }

    private void scheduleCitySearch(String query) {
        searchDebounce.stop();
        if (query == null || query.trim().length() < 2) {
            hideSearchDropdown();
            return;
        }
        searchDebounce.setOnFinished(e -> runCitySearch(query.trim()));
        searchDebounce.playFromStart();
    }

    private void runCitySearch(String query) {
        cancelSearchTask();
        Task<List<CityLocation>> searchTask = new Task<>() {
            @Override
            protected List<CityLocation> call() {
                try {
                    List<CityLocation> remote = context.getGeocodingService().search(query);
                    return remote.isEmpty() ? context.getGeocodingService().filterPresets(query) : remote;
                } catch (Exception ex) {
                    return context.getGeocodingService().filterPresets(query);
                }
            }
        };
        activeSearchTask = searchTask;
        searchTask.setOnSucceeded(e -> {
            if (searchTask != activeSearchTask || !visible) {
                return;
            }
            List<CityLocation> matches = searchTask.getValue();
            if (matches == null || matches.isEmpty()) {
                hideSearchDropdown();
            } else {
                searchDropdown.setItems(FXCollections.observableArrayList(matches));
                searchDropdown.setPrefHeight(Math.min(220, matches.size() * 34 + 12));
                searchDropdown.setVisible(true);
                searchDropdown.setManaged(true);
            }
        });
        Thread t = new Thread(searchTask, "daypulse-geocode");
        t.setDaemon(true);
        t.start();
    }

    private void chooseSearchedCity(CityLocation city) {
        hideSearchDropdown();
        suppressSearchTrigger = true;
        citySearchField.setText(city.displayLabel());
        suppressSearchTrigger = false;
        context.updateSettings(context.getSettings().withCity(city));
    }

    private void hideSearchDropdown() {
        if (searchDropdown != null) {
            searchDropdown.setVisible(false);
            searchDropdown.setManaged(false);
        }
    }

    private void onSettingsChanged(Settings updated) {
        if (visible && !pulseCredited && updated.onboardingCompleted()) {
            pulseCredited = true;
            context.getEventBus().publish(new DayPulseEvent.PulseViewed(
                    context.getClock().instant(), updated.city().name()));
        }
        if (!updated.city().equals(loadedCity)) {
            refresh();
        } else {
            renderCurrentState();
        }
    }

    private void renderCurrentState() {
        if (rootStack == null) {
            return;
        }
        Settings settings = context.getSettings();
        DemoOverrides overrides = context.getDemoOverrides();
        demoBadge.setVisible(overrides.hasActiveOverrides());
        demoBadge.setManaged(overrides.hasActiveOverrides());

        ThemeMode theme = context.resolveActiveThemeMode();
        stripChart.setThemeMode(theme);

        if (latestSnapshot == null) {
            return;
        }
        WeatherSnapshot effective = applyDemoOverrides(latestSnapshot);
        TemperatureUnit unit = settings.temperatureUnit();
        boolean use24h = settings.timeFormat().is24Hour();

        double nextTemp = unit.formatValue(effective.currentTempCelsius());
        if (activeTempCountUp != null) {
            activeTempCountUp.stop();
        }
        boolean reduce = context.getMotionSettings().isReduceMotion() || Motion.isReduceMotion();
        if (Double.isNaN(lastDisplayedTemp) || reduce) {
            tempLabel.setText(Math.round(nextTemp) + unit.getSymbol());
        } else {
            double fromTemp = lastDisplayedTemp;
            activeTempCountUp = Motion.countUp(
                    fromTemp, nextTemp, Motion.BASE,
                    val -> tempLabel.setText(Math.round(val) + unit.getSymbol()));
        }
        lastDisplayedTemp = nextTemp;
        conditionLabel.setText(effective.currentCondition().getLabel());

        LocalTime cityTime = TimeUtil.nowInZone(context.getClock(), effective.city().zoneId()).toLocalTime();
        SkyState sky = SkyState.compute(effective, cityTime, overrides);
        skyPhaseChip.setText(sky.phase().getLabel());

        AqiCategory aqiCat = effective.aqiCategory();
        aqiChip.getStyleClass().removeAll("chip-mint", "chip-amber", "chip-coral");
        aqiChip.getStyleClass().add(aqiCat.getChipClass());
        aqiChip.setText("US AQI " + effective.currentUsAqi() + " · " + aqiCat.getLabel());
        aqiChip.setDotColor(Color.web(aqiCat.getColorHex()));

        pm25Label.setText(String.format(Locale.ROOT, "PM2.5: %.1f µg/m³", effective.currentPm25()));
        uvLabel.setText(String.format(Locale.ROOT, "UV: %.1f", effective.currentUv()));
        sunTimesLabel.setText("Sun: " + TimeUtil.formatTime(effective.sunrise(), use24h)
                + " / " + TimeUtil.formatTime(effective.sunset(), use24h));

        int peakRain = effective.peakNext12hRainProbability();
        boolean showRainAlert = peakRain >= 40;
        rainAlertChip.setVisible(showRainAlert);
        rainAlertChip.setManaged(showRainAlert);
        if (showRainAlert) {
            rainAlertChip.setText("Rain alert: " + peakRain + "%");
        }

        offlineBadge.setVisible(effective.fromCache());
        offlineBadge.setManaged(effective.fromCache());
        updatedLabel.setText("Last updated " + TimeUtil.formatRelativeAge(effective.fetchedAt(), context.getClock().instant()));

        currentMood = context.getMoodMapper().mapMood(effective.currentCondition(), sky.phase());
        moodChip.setText("Soundtrack mood: " + currentMood.displayLabel() + " (" + currentMood.reason() + ")");

        latestAdvice = new CommuteAdvisor(
                settings.comfortMinC(),
                settings.comfortMaxC(),
                CommuteAdvisor.DEFAULT_UV_THRESHOLD).advise(effective, unit);
        renderAdvice(latestAdvice);

        stripChart.setData(
                effective.next24Hours(),
                unit,
                use24h,
                theme,
                context.getMotionSettings().isReduceMotion());
    }

    private void renderAdvice(CommuteAdvice advice) {
        CommuteWindow best = advice.bestWindow();
        windowTimeLabel.setText(formatWindowRange(best));
        windowScoreChip.setText(String.format(Locale.ROOT, "Score %.0f/100", best.score()));
        windowReasonLabel.setText(advice.summaryReason());

        gearChipsPane.getChildren().clear();
        for (String item : advice.gearAdvice()) {
            String chipStyle;
            if (item.startsWith("Mask")) {
                chipStyle = "chip-coral";
            } else if (item.startsWith("Umbrella")) {
                chipStyle = "chip-blue";
            } else if (item.startsWith("Sunscreen")) {
                chipStyle = "chip-amber";
            } else {
                chipStyle = "chip-mint";
            }
            gearChipsPane.getChildren().add(new Chip(item, chipStyle, null));
        }
        if (!gearChipsStaggered && !gearChipsPane.getChildren().isEmpty()
                && !context.getMotionSettings().isReduceMotion()) {
            gearChipsStaggered = true;
            Motion.stagger(gearChipsPane.getChildren(), 0.0, 8.0, Motion.FAST);
        }

        alternativesBox.getChildren().clear();
        if (advice.alternatives().isEmpty()) {
            Label none = new Label("No additional distinct windows today.");
            none.getStyleClass().addAll("type-12", "text-muted");
            alternativesBox.getChildren().add(none);
        } else {
            for (CommuteWindow alt : advice.alternatives()) {
                Label row = new Label(String.format(Locale.ROOT, "•  %s  (Score %.0f) — %s",
                        formatWindowRange(alt), alt.score(), alt.reason()));
                row.getStyleClass().addAll("type-12", "text-muted");
                row.setWrapText(true);
                alternativesBox.getChildren().add(row);
            }
        }
    }

    private WeatherSnapshot applyDemoOverrides(WeatherSnapshot base) {
        DemoOverrides ov = context.getDemoOverrides();
        if (!ov.hasActiveOverrides()) {
            return base;
        }
        WeatherCondition cond;
        switch (ov.weatherCondition()) {
            case CLEAR:
                cond = WeatherCondition.CLEAR;
                break;
            case CLOUDY:
                cond = WeatherCondition.OVERCAST;
                break;
            case RAIN:
                cond = WeatherCondition.RAIN;
                break;
            case HEAVY_RAIN:
                cond = WeatherCondition.HEAVY_RAIN;
                break;
            case STORM:
                cond = WeatherCondition.THUNDERSTORM;
                break;
            case LIVE:
            default:
                cond = base.currentCondition();
                break;
        }
        int cloud = ov.weatherCondition() == DemoOverrides.WeatherConditionOverride.LIVE
                ? base.currentCloudCover()
                : (int) Math.round(cond.getDefaultCloudCover() * 100.0);
        int aqi = ov.aqiOverride() == DemoOverrides.AqiOverride.LIVE
                ? base.currentUsAqi()
                : ov.aqiOverride().getValue();
        double pm25;
        if (ov.aqiOverride() == DemoOverrides.AqiOverride.LIVE) {
            pm25 = base.currentPm25();
        } else if (aqi > 150) {
            pm25 = 96.0;
        } else if (aqi > 60) {
            pm25 = 26.0;
        } else {
            pm25 = 6.0;
        }
        int overrideRainProb = -1;
        if (cond.isRainy()) {
            if (cond == WeatherCondition.HEAVY_RAIN || cond.isStorm()) {
                overrideRainProb = 90;
            } else {
                overrideRainProb = 65;
            }
        }

        List<HourlyPoint> sourceHours = base.next24Hours();
        List<HourlyPoint> patchedHours = new ArrayList<>(sourceHours.size());
        for (int i = 0; i < sourceHours.size(); i++) {
            HourlyPoint p = sourceHours.get(i);
            patchedHours.add(new HourlyPoint(
                    p.localTime(),
                    p.temperatureCelsius(),
                    overrideRainProb >= 0 ? overrideRainProb : p.precipitationProbability(),
                    p.uvIndex(),
                    ov.weatherCondition() == DemoOverrides.WeatherConditionOverride.LIVE ? p.condition() : cond,
                    cloud,
                    pm25,
                    aqi));
        }

        return new WeatherSnapshot(
                base.city(),
                base.currentTempCelsius(),
                cond,
                cloud,
                base.currentUv(),
                pm25,
                aqi,
                base.sunrise(),
                base.sunset(),
                patchedHours,
                base.fetchedAt(),
                base.fromCache());
    }

    private String formatWindowRange(CommuteWindow w) {
        boolean use24h = context.getSettings().timeFormat().is24Hour();
        DateTimeFormatter fmt = DateTimeFormatter.ofPattern(use24h ? "HH:mm" : "h:mm a");
        return w.start().format(fmt) + " – " + w.end().format(fmt);
    }

    private enum State { LOADING, READY, ERROR }

    private void showState(State state) {
        loadingBox.setVisible(state == State.LOADING);
        loadingBox.setManaged(state == State.LOADING);
        contentColumn.setVisible(state == State.READY);
        contentColumn.setManaged(state == State.READY);
        errorBox.setVisible(state == State.ERROR);
        errorBox.setManaged(state == State.ERROR);
        if (state == State.READY && !readyCardsStaggered && !context.getMotionSettings().isReduceMotion()) {
            readyCardsStaggered = true;
            Motion.stagger(contentColumn.getChildren(), 0.0, 12.0, Motion.FAST);
        }
    }

    private void cancelActiveTasks() {
        cancelWeatherTask();
        cancelSearchTask();
    }

    private void cancelWeatherTask() {
        if (activeWeatherTask != null) {
            activeWeatherTask.cancel(true);
            activeWeatherTask = null;
        }
    }

    private void cancelSearchTask() {
        if (activeSearchTask != null) {
            activeSearchTask.cancel(true);
            activeSearchTask = null;
        }
    }
}
