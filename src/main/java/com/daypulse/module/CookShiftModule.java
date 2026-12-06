package com.daypulse.module;

import com.daypulse.app.AppContext;
import com.daypulse.cook.AirFryerConverter;
import com.daypulse.cook.Ingredient;
import com.daypulse.cook.IngredientParser;
import com.daypulse.cook.IngredientSubstituter;
import com.daypulse.cook.NutritionService;
import com.daypulse.cook.Recipe;
import com.daypulse.cook.RecipeScaler;
import com.daypulse.cook.RecipeStep;
import com.daypulse.cook.TimelineRunner;
import com.daypulse.cook.TimelineScheduler;
import com.daypulse.core.DayPulseEvent;
import com.daypulse.core.DayPulseModule;
import com.daypulse.core.DigestSection;
import com.daypulse.ui.Card;
import com.daypulse.ui.Chip;
import com.daypulse.ui.FrameClock;
import com.daypulse.ui.Motion;
import com.daypulse.ui.MotionTokens;
import com.daypulse.ui.TimelineCanvas;
import com.daypulse.ui.controls.AnimatedTabs;
import com.daypulse.ui.controls.ModernComboBox;
import com.daypulse.ui.controls.ModernSlider;
import com.daypulse.ui.controls.SegmentedControl;
import com.daypulse.ui.controls.SmoothScroll;
import com.daypulse.ui.controls.StateBanner;
import com.daypulse.ui.controls.Stepper;
import com.daypulse.ui.controls.SvgIcons;
import com.daypulse.ui.controls.ToggleSwitch;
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
import javafx.scene.control.ContentDisplay;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TextField;
import javafx.scene.image.ImageView;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.media.AudioClip;
import javafx.scene.shape.Rectangle;

import java.net.URL;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * CookShift workspace: TheMealDB search + schema.org Recipe URL scraper,
 * fraction/metric scaler, Air Fryer converter, dietary substituter, Open Food Facts
 * nutrition estimator, and synchronized multi-dish Kitchen Timeline with ducked chimes.
 */
public class CookShiftModule extends DayPulseModule {

    private static final Logger LOG = Logger.getLogger(CookShiftModule.class.getName());

    private final AppContext context;
    private final TimelineRunner timelineRunner;
    private final TimelineCanvas timelineCanvas = new TimelineCanvas();
    private final List<Recipe> timelineDishes = new ArrayList<>();

    private FrameClock.FrameListener timelineListener;
    private boolean moduleVisible = false;
    private long lastTickSecMark = -1L;
    private LocalTime timelineStartClock = LocalTime.now();
    private AudioClip chimeClip;

    private TextField searchOrUrlField;
    private Label searchStatusLabel;
    private ListView<Recipe> recipeListView;

    private ImageView thumbView;
    private StackPane thumbHolder;
    private Label recipeTitleLabel;
    private Chip recipeCategoryChip;
    private Chip recipeAttributionChip;
    private Label recipeTimeLabel;
    private Stepper servingsStepper;
    private SegmentedControl<Boolean> unitSegment;

    private ListView<Ingredient> ingredientListView;
    private VBox substitutionBox;
    private ListView<String> stepsListView;
    private ToggleSwitch airFryerModeBtn;
    private TextField manualOvenTempField;
    private SegmentedControl<String> manualOvenScaleSegment;
    private TextField manualOvenMinField;
    private Label manualAirFryerResultLabel;

    private Label kcalStatLabel;
    private Label proteinStatLabel;
    private Label carbsStatLabel;
    private Label fatStatLabel;
    private Label nutritionMetaLabel;
    private ListView<NutritionService.IngredientNutrition> nutritionBreakdownList;

    private FlowPane timelineDishChipsPane;
    private ComboBox<String> targetServeTimeCombo;
    private Label timelineStatusLabel;
    private Label timelineAlertBanner;
    private Label busyWarningLabel;
    private Label selectedStepLabel;
    private Button timelineStartBtn;
    private AnimatedTabs inspectorTabs;

    private Recipe baseRecipe;
    private Recipe scaledRecipe;
    private NutritionService.RecipeNutritionSummary latestNutrition;
    private boolean metricUnits = false;
    private String loadedThumbId = "";
    private Task<?> activeFetchTask;
    private final Set<String> firstStaggeredLists = new HashSet<>();
    private boolean quickChipsStaggered = false;

    public CookShiftModule(AppContext context) {
        super(
                "cookshift",
                "CookShift",
                "Recipe scaling, conversions, nutrition estimates, and multi-dish timing",
                "chip-mint");
        this.context = context;
        this.timelineRunner = new TimelineRunner(context.getClock());
        this.timelineStartClock = TimeUtil.nowInZone(
                context.getClock(), context.getSettings().city().zoneId()).toLocalTime();
        initChimeQuietly();
        this.context.getEventBus().subscribe(DayPulseEvent.SettingsChanged.class,
                e -> Platform.runLater(() -> {
                    if (!timelineRunner.isRunning() && timelineRunner.currentElapsedSeconds() == 0) {
                        timelineStartClock = TimeUtil.nowInZone(
                                context.getClock(), e.settings().city().zoneId()).toLocalTime();
                    }
                    if (timelineStatusLabel != null) {
                        updateTimelineUi();
                    }
                }));
    }

    @Override
    public Node createIcon() {
        return SvgIcons.sized(SvgIcons.Icon.FLAME, 20);
    }

    @Override
    protected Node buildView() {
        VBox root = new VBox(12);
        root.setMaxWidth(1120);
        root.setPadding(new Insets(2, 0, 8, 0));

        HBox toolbar = buildToolbar();
        HBox split = new HBox(14, buildLeftColumn(), buildRightInspector());
        split.setAlignment(Pos.TOP_CENTER);
        VBox.setVgrow(split, Priority.ALWAYS);

        root.getChildren().addAll(toolbar, split);

        setupTimelineLoop();
        List<Recipe> samples = buildOfflineStarterRecipes();
        recipeListView.setItems(FXCollections.observableArrayList(samples));
        loadBaseRecipe(samples.get(0), false);
        refreshTimelinePlan();
        return root;
    }

    @Override
    public void onShow() {
        moduleVisible = true;
        if (timelineListener != null && timelineRunner.isRunning()) {
            lastTickSecMark = -1L;
            FrameClock.getInstance().register(timelineListener);
        }
    }

    @Override
    public void onHide() {
        moduleVisible = false;
        FrameClock.getInstance().unregister(timelineListener);
        cancelActiveFetch();
    }

    @Override
    public DigestSection toDigestSection() {
        if (scaledRecipe == null) {
            return super.toDigestSection();
        }
        String kcalInfo = latestNutrition != null && latestNutrition.matchedCount() > 0
                ? String.format(Locale.ROOT, " · ~%.0f kcal/serving", latestNutrition.perServingKcal())
                : "";
        String timelineInfo = timelineDishes.isEmpty()
                ? ""
                : " · Timeline: " + timelineDishes.size() + " dish(es) (" + timelineRunner.getPlan().totalDurationMinutes() + " min)";
        String plain = scaledRecipe.title() + " (" + scaledRecipe.servings() + " servings)" + kcalInfo + timelineInfo;
        String html = "<p>Active recipe: <strong>" + HtmlEscape.escape(scaledRecipe.title())
                + "</strong> (" + scaledRecipe.servings() + " servings"
                + HtmlEscape.escape(metricUnits ? ", Metric" : ", Imperial") + ")</p>"
                + (!kcalInfo.isEmpty() ? "<p>Nutrition: " + HtmlEscape.escape(kcalInfo.substring(3)) + "</p>" : "")
                + (!timelineInfo.isEmpty() ? "<p>" + HtmlEscape.escape(timelineInfo.substring(3)) + "</p>" : "");
        return new DigestSection("cookshift", "CookShift", "#6EE7B7", html, plain, 3);
    }

    private HBox buildToolbar() {
        searchOrUrlField = new TextField();
        searchOrUrlField.setPromptText("Search TheMealDB (e.g. Pasta, Chicken, Curry) or paste any recipe URL...");
        searchOrUrlField.getStyleClass().add("dp-field");
        searchOrUrlField.setOnAction(e -> triggerSearchOrScrape());

        Button searchBtn = new Button("Search MealDB");
        searchBtn.getStyleClass().addAll("dp-primary-btn", "type-12");
        searchBtn.setMinWidth(Region.USE_PREF_SIZE);
        searchBtn.setOnAction(e -> runMealDbSearchAsync(searchOrUrlField.getText()));
        MotionTokens.installPressScale(searchBtn, () -> context.getMotionSettings().isReduceMotion());

        Button scrapeBtn = new Button("Scrape URL");
        scrapeBtn.getStyleClass().addAll("dp-secondary-btn", "type-12");
        scrapeBtn.setMinWidth(Region.USE_PREF_SIZE);
        scrapeBtn.setOnAction(e -> runUrlScrapeAsync(searchOrUrlField.getText()));

        Button randomBtn = new Button("Surprise Me");
        randomBtn.getStyleClass().addAll("dp-secondary-btn", "type-12");
        randomBtn.setMinWidth(Region.USE_PREF_SIZE);
        randomBtn.setOnAction(e -> runRandomMealAsync());

        HBox bar = new HBox(8, searchOrUrlField, searchBtn, scrapeBtn, randomBtn);
        HBox.setHgrow(searchOrUrlField, Priority.ALWAYS);
        bar.setAlignment(Pos.CENTER_LEFT);
        return bar;
    }

    private VBox buildLeftColumn() {
        VBox col = new VBox(10);
        col.setPrefWidth(420);
        col.setMinWidth(380);

        Card catalogCard = new Card(8);
        FlowPane quickChips = new FlowPane(6, 6);
        for (String term : List.of("Arrabiata", "Chicken", "Curry", "Salmon")) {
            Button b = new Button(term);
            b.getStyleClass().addAll("chip-btn", "type-12");
            b.setMinWidth(Region.USE_PREF_SIZE);
            b.setOnAction(e -> {
                searchOrUrlField.setText(term);
                runMealDbSearchAsync(term);
            });
            quickChips.getChildren().add(b);
        }
        if (!quickChipsStaggered && !context.getMotionSettings().isReduceMotion()) {
            quickChipsStaggered = true;
            Motion.stagger(quickChips.getChildren(), 0.0, 6.0, Motion.FAST);
        }

        searchStatusLabel = new Label("Ready offline with starter dishes, or search live via TheMealDB / URL.");
        searchStatusLabel.getStyleClass().addAll("type-12", "text-muted");
        searchStatusLabel.setWrapText(true);
        searchStatusLabel.setMinHeight(Region.USE_PREF_SIZE);

        recipeListView = new ListView<>();
        recipeListView.setPrefHeight(164);
        recipeListView.setMinHeight(136);
        recipeListView.setPlaceholder(StateBanner.placeholder("No recipes loaded yet."));
        SmoothScroll.attachListView(recipeListView);
        recipeListView.setCellFactory(lv -> new ListCell<>() {
            private final Label titleLbl = new Label();
            private final Label subLbl = new Label();
            private final VBox box = new VBox(2, titleLbl, subLbl);
            {
                titleLbl.getStyleClass().add("type-14");
                titleLbl.setStyle("-fx-font-weight: bold;");
                subLbl.getStyleClass().addAll("type-12", "text-muted");
                box.setMinWidth(0);
                box.prefWidthProperty().bind(lv.widthProperty().subtract(34));
            }
            @Override
            protected void updateItem(Recipe item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) {
                    setGraphic(null);
                    setText(null);
                } else {
                    titleLbl.setText(item.title());
                    subLbl.setText(item.totalMinutes() + " min  ·  " + item.attribution());
                    setText(null);
                    setGraphic(box);
                }
            }
        });
        recipeListView.getSelectionModel().selectedItemProperty().addListener((o, ov, nv) -> {
            if (nv != null) {
                loadBaseRecipe(nv, false);
            }
        });
        recipeListView.itemsProperty().addListener((o, ov, nv) ->
                Motion.staggerListViewOnFirstLoad(recipeListView, firstStaggeredLists, "recipes"));

        catalogCard.getChildren().addAll(quickChips, searchStatusLabel, recipeListView);

        Card heroCard = new Card(8);
        thumbView = new ImageView();
        thumbView.setFitWidth(68);
        thumbView.setFitHeight(68);
        thumbView.setPreserveRatio(false);
        thumbView.setVisible(false);
        Rectangle clip = new Rectangle(68, 68);
        clip.setArcWidth(14);
        clip.setArcHeight(14);
        thumbView.setClip(clip);

        thumbHolder = new StackPane(SvgIcons.sized(SvgIcons.Icon.FLAME, 26), thumbView);
        thumbHolder.setMinSize(68, 68);
        thumbHolder.setMaxSize(68, 68);
        thumbHolder.setStyle("-fx-background-radius: 14px; -fx-background-color: rgba(110, 231, 183, 0.16);");

        recipeTitleLabel = new Label("Select a recipe");
        recipeTitleLabel.getStyleClass().addAll("font-serif", "type-20");
        recipeTitleLabel.setWrapText(true);
        recipeTitleLabel.setMinHeight(Region.USE_PREF_SIZE);

        recipeCategoryChip = new Chip("Starter", "chip-mint", null);
        recipeAttributionChip = new Chip("Built-in", "chip-blue", null);
        recipeCategoryChip.setMinWidth(Region.USE_PREF_SIZE);
        recipeAttributionChip.setMinWidth(Region.USE_PREF_SIZE);
        FlowPane chipRow = new FlowPane(6, 6, recipeCategoryChip, recipeAttributionChip);

        recipeTimeLabel = new Label("Prep -- min  ·  Cook -- min");
        recipeTimeLabel.getStyleClass().addAll("type-12", "text-muted");
        recipeTimeLabel.setWrapText(true);
        recipeTimeLabel.setMinHeight(Region.USE_PREF_SIZE);

        VBox titleCol = new VBox(4, recipeTitleLabel, chipRow, recipeTimeLabel);
        HBox.setHgrow(titleCol, Priority.ALWAYS);
        HBox headRow = new HBox(12, thumbHolder, titleCol);
        headRow.setAlignment(Pos.CENTER_LEFT);

        // Scaling & units bar
        servingsStepper = new Stepper(1, 24, 4, 1);
        servingsStepper.setDisplayMinWidth(96);
        servingsStepper.setValueFormatter(v -> v + (v == 1 ? " serving" : " servings"));
        servingsStepper.valueProperty().addListener((o, ov, nv) -> applyScaling(nv.intValue(), true));

        unitSegment = new SegmentedControl<>(List.of(
                new SegmentedControl.Segment<>(false, "Imperial"),
                new SegmentedControl.Segment<>(true, "Metric")
        ));
        unitSegment.setAccentTone(ModernSlider.AccentTone.MINT);
        unitSegment.selectedValueProperty().addListener((o, ov, nv) -> {
            if (nv != null) {
                metricUnits = nv;
                applyScaling(servingsStepper.getValue(), false);
            }
        });

        HBox scaleRow = new HBox(10, servingsStepper, unitSegment);
        scaleRow.setAlignment(Pos.CENTER_LEFT);

        Button addToTimelineBtn = new Button("+ Add to Timeline");
        addToTimelineBtn.getStyleClass().addAll("dp-primary-btn", "type-12");
        addToTimelineBtn.setMinWidth(Region.USE_PREF_SIZE);
        addToTimelineBtn.setMaxWidth(Double.MAX_VALUE);
        addToTimelineBtn.setOnAction(e -> {
            if (scaledRecipe != null) {
                addDishToTimeline(scaledRecipe);
                inspectorTabs.selectTab("timeline");
            }
        });

        HBox controlsRow = new HBox(8, addToTimelineBtn);
        HBox.setHgrow(addToTimelineBtn, Priority.ALWAYS);

        heroCard.getChildren().addAll(headRow, scaleRow, controlsRow);
        col.getChildren().addAll(catalogCard, heroCard);
        return col;
    }

    private Card buildRightInspector() {
        Card card = new Card(10);
        HBox.setHgrow(card, Priority.ALWAYS);
        card.setMaxWidth(Double.MAX_VALUE);

        inspectorTabs = new AnimatedTabs();
        inspectorTabs.setAccentTone(ModernSlider.AccentTone.MINT);
        VBox.setVgrow(inspectorTabs, Priority.ALWAYS);

        inspectorTabs.setTabs(List.of(
                buildIngredientsTab(),
                buildStepsAndConverterTab(),
                buildNutritionTab(),
                buildTimelineTab()
        ));
        card.getChildren().add(inspectorTabs);
        return card;
    }

    private AnimatedTabs.TabSpec buildIngredientsTab() {
        Label hint = new Label("Click any ingredient to view dietary or pantry substitutions scaled to your servings:");
        hint.getStyleClass().addAll("type-12", "text-muted");
        hint.setWrapText(true);

        ingredientListView = new ListView<>();
        ingredientListView.setPrefHeight(225);
        ingredientListView.setMinHeight(150);
        ingredientListView.setPlaceholder(StateBanner.placeholder("Select a recipe to inspect scaled ingredients."));
        SmoothScroll.attachListView(ingredientListView);
        VBox.setVgrow(ingredientListView, Priority.ALWAYS);
        ingredientListView.setCellFactory(lv -> new ListCell<>() {
            @Override
            protected void updateItem(Ingredient item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) {
                    setText(null);
                } else {
                    setText(item.displayText());
                    setWrapText(true);
                    prefWidthProperty().bind(lv.widthProperty().subtract(28));
                }
            }
        });
        ingredientListView.getSelectionModel().selectedItemProperty().addListener((o, ov, nv) -> showSubstitutionsFor(nv));

        substitutionBox = new VBox(6);
        substitutionBox.getStyleClass().add("glass-card-subtle");
        Label defaultSubLabel = new Label("Select an ingredient above (e.g. butter, buttermilk, garlic, egg) to check swaps.");
        defaultSubLabel.getStyleClass().addAll("type-12", "text-muted");
        defaultSubLabel.setWrapText(true);
        substitutionBox.getChildren().add(defaultSubLabel);

        VBox content = new VBox(10, hint, ingredientListView, substitutionBox);
        content.setPadding(new Insets(10, 0, 0, 0));
        return new AnimatedTabs.TabSpec("ingredients", "Ingredients & Swaps", content);
    }

    private AnimatedTabs.TabSpec buildStepsAndConverterTab() {
        airFryerModeBtn = new ToggleSwitch("Air Fryer Mode (-25°F / -20%)");
        airFryerModeBtn.setAccentTone(ModernSlider.AccentTone.MINT);
        airFryerModeBtn.setOnAction(e -> renderSteps());

        manualOvenTempField = new TextField("400");
        manualOvenTempField.setPrefWidth(64);
        manualOvenTempField.getStyleClass().add("dp-field");

        manualOvenScaleSegment = new SegmentedControl<>(List.of(
                new SegmentedControl.Segment<>("°F", "°F"),
                new SegmentedControl.Segment<>("°C", "°C")
        ));
        manualOvenScaleSegment.setAccentTone(ModernSlider.AccentTone.CORAL);
        manualOvenScaleSegment.setSelectedValue("°F");

        manualOvenMinField = new TextField("25");
        manualOvenMinField.setPrefWidth(58);
        manualOvenMinField.getStyleClass().add("dp-field");

        Button convertBtn = new Button("Convert");
        convertBtn.getStyleClass().addAll("dp-secondary-btn", "type-12");
        convertBtn.setMinWidth(Region.USE_PREF_SIZE);
        convertBtn.setOnAction(e -> runManualAirFryerConversion());

        manualAirFryerResultLabel = new Label("Air Fryer: 375 °F (190 °C) for 20 min · shake at min 10");
        manualAirFryerResultLabel.getStyleClass().addAll("type-12");
        manualAirFryerResultLabel.setWrapText(true);
        manualAirFryerResultLabel.setMinHeight(Region.USE_PREF_SIZE);

        Label ovenLbl = new Label("Oven:");
        ovenLbl.setMinWidth(Region.USE_PREF_SIZE);
        Label minLbl = new Label("Min:");
        minLbl.setMinWidth(Region.USE_PREF_SIZE);
        FlowPane converterRow = new FlowPane(8, 6, airFryerModeBtn, ovenLbl, manualOvenTempField,
                manualOvenScaleSegment, minLbl, manualOvenMinField, convertBtn);
        converterRow.setAlignment(Pos.CENTER_LEFT);

        stepsListView = new ListView<>();
        stepsListView.setPrefHeight(265);
        stepsListView.setMinHeight(175);
        stepsListView.setPlaceholder(StateBanner.placeholder("No cooking steps loaded."));
        SmoothScroll.attachListView(stepsListView);
        VBox.setVgrow(stepsListView, Priority.ALWAYS);
        stepsListView.setCellFactory(lv -> new ListCell<>() {
            @Override
            protected void updateItem(String item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) {
                    setText(null);
                } else {
                    setText(item);
                    setWrapText(true);
                    prefWidthProperty().bind(lv.widthProperty().subtract(28));
                }
            }
        });

        VBox content = new VBox(10, converterRow, manualAirFryerResultLabel, stepsListView);
        content.setPadding(new Insets(10, 0, 0, 0));
        return new AnimatedTabs.TabSpec("steps", "Steps & Air Fryer", content);
    }

    private AnimatedTabs.TabSpec buildNutritionTab() {
        kcalStatLabel = new Label("-- kcal");
        proteinStatLabel = new Label("-- g");
        carbsStatLabel = new Label("-- g");
        fatStatLabel = new Label("-- g");

        HBox macroRow = new HBox(10,
                statTile("Calories / serving", kcalStatLabel),
                statTile("Protein", proteinStatLabel),
                statTile("Carbs", carbsStatLabel),
                statTile("Fat", fatStatLabel));

        Button enrichBtn = new Button("Enrich Unmatched via Open Food Facts");
        enrichBtn.getStyleClass().addAll("dp-secondary-btn", "type-12");
        enrichBtn.setOnAction(e -> runLiveNutritionEnrichmentAsync());

        nutritionMetaLabel = new Label(NutritionService.ATTRIBUTION_DISCLAIMER);
        nutritionMetaLabel.getStyleClass().addAll("type-12", "text-muted");
        nutritionMetaLabel.setWrapText(true);

        nutritionBreakdownList = new ListView<>();
        nutritionBreakdownList.setPrefHeight(290);
        nutritionBreakdownList.setPlaceholder(StateBanner.placeholder("Select a recipe to view nutrition estimates."));
        SmoothScroll.attachListView(nutritionBreakdownList);
        nutritionBreakdownList.setCellFactory(lv -> new ListCell<>() {
            @Override
            protected void updateItem(NutritionService.IngredientNutrition item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) {
                    setText(null);
                } else if (item.estimatedGrams() <= 0) {
                    setText(item.ingredientDisplay() + "  —  " + item.sourceTag());
                } else {
                    setText(String.format(Locale.ROOT,
                            "%s (~%.0fg)  ·  %.0f kcal  |  P %.1fg  C %.1fg  F %.1fg  [%s]",
                            item.ingredientDisplay(), item.estimatedGrams(), item.kcal(),
                            item.proteinGrams(), item.carbsGrams(), item.fatGrams(), item.sourceTag()));
                }
            }
        });

        VBox content = new VBox(10, macroRow, enrichBtn, nutritionMetaLabel, nutritionBreakdownList);
        content.setPadding(new Insets(10, 0, 0, 0));
        return new AnimatedTabs.TabSpec("nutrition", "Nutrition (Est.)", content);
    }

    private AnimatedTabs.TabSpec buildTimelineTab() {
        timelineDishChipsPane = new FlowPane(6, 6);

        targetServeTimeCombo = new ModernComboBox<>(FXCollections.observableArrayList(
                "Start now (countdown)",
                "Finish in 30 min",
                "Finish in 45 min",
                "Finish in 60 min",
                "Tonight 7:00 PM",
                "Tonight 7:30 PM",
                "Tonight 8:00 PM",
                "Tonight 8:30 PM"
        ));
        targetServeTimeCombo.setValue("Start now (countdown)");
        targetServeTimeCombo.setAccessibleText("Kitchen target serve time");
        targetServeTimeCombo.setOnAction(e -> refreshTimelineTargetClock());

        Button loadDemoBtn = new Button("Load 2-Dish Pair");
        loadDemoBtn.getStyleClass().addAll("dp-secondary-btn", "type-12");
        loadDemoBtn.setMinWidth(Region.USE_PREF_SIZE);
        loadDemoBtn.setOnAction(e -> {
            timelineDishes.clear();
            timelineDishes.addAll(buildOfflineStarterRecipes());
            refreshTimelinePlan();
        });

        Button clearTimelineBtn = new Button("Clear Dishes");
        clearTimelineBtn.getStyleClass().addAll("dp-secondary-btn", "type-12");
        clearTimelineBtn.setMinWidth(Region.USE_PREF_SIZE);
        clearTimelineBtn.setOnAction(e -> {
            timelineDishes.clear();
            timelineRunner.reset();
            refreshTimelinePlan();
        });

        timelineStartBtn = new Button("Start Timeline");
        timelineStartBtn.getStyleClass().addAll("dp-primary-btn", "type-12");
        timelineStartBtn.setMinWidth(Region.USE_PREF_SIZE);
        timelineStartBtn.setOnAction(e -> toggleTimelineRunning());

        Button resetBtn = new Button("Reset");
        resetBtn.getStyleClass().addAll("dp-secondary-btn", "type-12");
        resetBtn.setMinWidth(Region.USE_PREF_SIZE);
        resetBtn.setOnAction(e -> {
            timelineRunner.reset();
            lastTickSecMark = -1L;
            timelineStartBtn.setText("Start Timeline");
            updateTimelineUi();
        });

        Button testAdvanceBtn = new Button("+1m Step");
        testAdvanceBtn.getStyleClass().addAll("dp-secondary-btn", "type-12");
        testAdvanceBtn.setMinWidth(Region.USE_PREF_SIZE);
        testAdvanceBtn.setOnAction(e -> advanceTimelineForDemo(60));

        FlowPane controls = new FlowPane(8, 6,
                targetServeTimeCombo, timelineStartBtn, resetBtn, testAdvanceBtn, loadDemoBtn, clearTimelineBtn);
        controls.setAlignment(Pos.CENTER_LEFT);

        timelineStatusLabel = new Label("Add dishes to align every step to a simultaneous finish.");
        timelineStatusLabel.getStyleClass().addAll("type-12", "text-muted");
        timelineStatusLabel.setWrapText(true);

        busyWarningLabel = new Label("");
        busyWarningLabel.getStyleClass().add("type-12");
        busyWarningLabel.setStyle("-fx-text-fill: -dp-accent-coral;");
        busyWarningLabel.setWrapText(true);
        busyWarningLabel.setVisible(false);
        busyWarningLabel.setManaged(false);

        timelineAlertBanner = new Label("");
        timelineAlertBanner.getStyleClass().add("glass-card-subtle");
        timelineAlertBanner.setMaxWidth(Double.MAX_VALUE);
        timelineAlertBanner.setWrapText(true);
        timelineAlertBanner.setVisible(false);
        timelineAlertBanner.setManaged(false);

        ScrollPane canvasScroll = new ScrollPane(timelineCanvas);
        canvasScroll.setFitToWidth(true);
        canvasScroll.setPrefHeight(220);
        SmoothScroll.attach(canvasScroll);
        timelineCanvas.widthProperty().bind(canvasScroll.widthProperty().subtract(16));
        timelineCanvas.setOnStepSelected(step -> selectedStepLabel.setText(
                String.format(Locale.ROOT, "Selected: %s — Step %d (%s, min %d–%d): %s",
                        step.dishTitle(), step.stepNumber(), step.kind().getLabel(),
                        step.startMinute(), step.endMinute(), step.instruction())));

        selectedStepLabel = new Label("Click any timeline bar to inspect exact step instructions & timing.");
        selectedStepLabel.getStyleClass().addAll("type-12", "text-muted");
        selectedStepLabel.setWrapText(true);

        VBox content = new VBox(8,
                timelineDishChipsPane, controls, timelineStatusLabel,
                busyWarningLabel, timelineAlertBanner, canvasScroll, selectedStepLabel);
        content.setPadding(new Insets(10, 0, 0, 0));
        return new AnimatedTabs.TabSpec("timeline", "Kitchen Timeline", content);
    }

    private VBox statTile(String label, Label valueLabel) {
        VBox box = new VBox(2);
        box.getStyleClass().add("glass-card-subtle");
        HBox.setHgrow(box, Priority.ALWAYS);
        valueLabel.getStyleClass().addAll("font-serif", "type-20");
        Label caption = new Label(label);
        caption.getStyleClass().addAll("type-12", "text-muted");
        box.getChildren().addAll(valueLabel, caption);
        return box;
    }

    private void triggerSearchOrScrape() {
        String text = searchOrUrlField.getText();
        if (text != null && (text.trim().startsWith("http://") || text.trim().startsWith("https://"))) {
            runUrlScrapeAsync(text);
        } else {
            runMealDbSearchAsync(text);
        }
    }

    private void runMealDbSearchAsync(String query) {
        cancelActiveFetch();
        searchStatusLabel.setText("Searching TheMealDB...");
        Task<List<Recipe>> task = new Task<>() {
            @Override
            protected List<Recipe> call() throws Exception {
                return context.getMealDbRecipeSource().search(query);
            }
        };
        activeFetchTask = task;
        task.setOnSucceeded(e -> {
            if (task != activeFetchTask) {
                return;
            }
            List<Recipe> found = task.getValue();
            if (found.isEmpty()) {
                searchStatusLabel.setText("No TheMealDB matches for '" + query + "'.");
                return;
            }
            recipeListView.setItems(FXCollections.observableArrayList(found));
            recipeListView.getSelectionModel().select(0);
            searchStatusLabel.setText("Loaded " + found.size() + " recipe(s) from TheMealDB.");
        });
        task.setOnFailed(e -> {
            if (task == activeFetchTask) {
                Throwable ex = task.getException();
                searchStatusLabel.setText(ex != null ? ex.getMessage() : "TheMealDB unavailable offline.");
            }
        });
        startDaemon(task, "daypulse-mealdb");
    }

    private void runRandomMealAsync() {
        cancelActiveFetch();
        searchStatusLabel.setText("Fetching a random dish from TheMealDB...");
        Task<Optional<Recipe>> task = new Task<>() {
            @Override
            protected Optional<Recipe> call() throws Exception {
                return context.getMealDbRecipeSource().randomRecipe();
            }
        };
        activeFetchTask = task;
        task.setOnSucceeded(e -> {
            if (task == activeFetchTask && task.getValue().isPresent()) {
                Recipe r = task.getValue().get();
                recipeListView.setItems(FXCollections.observableArrayList(r));
                recipeListView.getSelectionModel().select(0);
                searchStatusLabel.setText("Loaded random meal: " + r.title());
            }
        });
        task.setOnFailed(e -> {
            if (task == activeFetchTask) {
                Throwable ex = task.getException();
                searchStatusLabel.setText(ex != null ? ex.getMessage() : "Could not load random recipe.");
            }
        });
        startDaemon(task, "daypulse-mealdb-random");
    }

    private void runUrlScrapeAsync(String url) {
        cancelActiveFetch();
        searchStatusLabel.setText("Reading recipe page (JSON-LD & clean HTML)...");
        Task<Optional<Recipe>> task = new Task<>() {
            @Override
            protected Optional<Recipe> call() throws Exception {
                return context.getRecipeScraper().findByIdOrUrl(url);
            }
        };
        activeFetchTask = task;
        task.setOnSucceeded(e -> {
            if (task == activeFetchTask && task.getValue().isPresent()) {
                Recipe r = task.getValue().get();
                List<Recipe> current = new ArrayList<>(recipeListView.getItems());
                current.add(0, r);
                recipeListView.setItems(FXCollections.observableArrayList(current));
                recipeListView.getSelectionModel().select(0);
                searchStatusLabel.setText("Extracted '" + r.title() + "' (" + r.ingredients().size() + " ingredients).");
            }
        });
        task.setOnFailed(e -> {
            if (task == activeFetchTask) {
                Throwable ex = task.getException();
                searchStatusLabel.setText(ex != null ? ex.getMessage() : "Could not scrape recipe URL.");
            }
        });
        startDaemon(task, "daypulse-recipe-scrape");
    }

    private void loadBaseRecipe(Recipe recipe, boolean publishScaledEvent) {
        if (recipe == null) {
            return;
        }
        this.baseRecipe = recipe;
        int sliderServings = Math.max(1, Math.min(24, recipe.servings()));
        servingsStepper.setValue(sliderServings);
        applyScaling(sliderServings, publishScaledEvent);
        loadThumbnailAsync(recipe);
    }

    private void applyScaling(int targetServings, boolean publishEvent) {
        if (baseRecipe == null) {
            return;
        }
        this.scaledRecipe = RecipeScaler.scale(baseRecipe, targetServings, metricUnits);
        recipeTitleLabel.setText(scaledRecipe.title());
        recipeCategoryChip.setText(scaledRecipe.category().isBlank() ? "Dish" : scaledRecipe.category());
        recipeAttributionChip.setText(scaledRecipe.attribution());
        recipeTimeLabel.setText(String.format(Locale.ROOT, "Prep %dm  ·  Cook %dm  ·  Total %dm",
                scaledRecipe.prepMinutes(), scaledRecipe.cookMinutes(), scaledRecipe.totalMinutes()));

        ingredientListView.setItems(FXCollections.observableArrayList(scaledRecipe.ingredients()));
        if (!scaledRecipe.ingredients().isEmpty()) {
            showSubstitutionsFor(scaledRecipe.ingredients().get(0));
        }
        renderSteps();
        updateNutritionEstimate(false);

        if (publishEvent) {
            context.getEventBus().publish(new DayPulseEvent.RecipeScaled(
                    context.getClock().instant(), scaledRecipe.title(), scaledRecipe.servings()));
        }
    }

    private void showSubstitutionsFor(Ingredient ingredient) {
        substitutionBox.getChildren().clear();
        if (ingredient == null) {
            return;
        }
        List<IngredientSubstituter.SubstitutionOption> swaps = context.getIngredientSubstituter().findSubstitutions(ingredient);
        Label heading = new Label("Swaps for: " + ingredient.displayText());
        heading.getStyleClass().add("type-14");
        substitutionBox.getChildren().add(heading);
        if (swaps.isEmpty()) {
            Label none = new Label("No curated dietary or pantry swap needed for this ingredient.");
            none.getStyleClass().addAll("type-12", "text-muted");
            substitutionBox.getChildren().add(none);
            return;
        }
        for (IngredientSubstituter.SubstitutionOption opt : swaps) {
            String tags = opt.tags().isEmpty() ? "" : " [" + String.join(", ", opt.tags()) + "]";
            Label line = new Label("• " + opt.substituteName() + tags + " — " + opt.scaledAmountPreview());
            line.getStyleClass().add("type-12");
            line.setWrapText(true);
            Label note = new Label("  " + opt.note());
            note.getStyleClass().addAll("type-12", "text-muted");
            note.setWrapText(true);
            substitutionBox.getChildren().addAll(line, note);
        }
    }

    private void renderSteps() {
        if (scaledRecipe == null) {
            return;
        }
        boolean afMode = airFryerModeBtn != null && airFryerModeBtn.isSelected();
        List<AirFryerConverter.AirFryerResult> afConversions = afMode
                ? AirFryerConverter.convertRecipeSteps(scaledRecipe)
                : List.of();
        List<String> lines = new ArrayList<>();
        int afIndex = 0;
        for (RecipeStep step : scaledRecipe.steps()) {
            String base = String.format(Locale.ROOT, "Step %d (~%d min): %s",
                    step.stepNumber(), step.durationMinutes(), step.instruction());
            if (afMode && step.instruction().toLowerCase(Locale.ROOT).matches(".*\\b(bake|roast|broil|preheat)\\b.*")
                    && afIndex < afConversions.size()) {
                base += "\n   -> Air Fryer: " + afConversions.get(afIndex++).summaryLine();
            }
            lines.add(base);
        }
        stepsListView.setItems(FXCollections.observableArrayList(lines));
    }

    private void runManualAirFryerConversion() {
        try {
            double temp = Double.parseDouble(manualOvenTempField.getText().trim());
            int mins = Integer.parseInt(manualOvenMinField.getText().trim());
            boolean celsius = "°C".equals(manualOvenScaleSegment.getSelectedValue());
            AirFryerConverter.AirFryerResult res = AirFryerConverter.convert(temp, celsius, mins);
            manualAirFryerResultLabel.setText("Air Fryer: " + res.summaryLine() + "  (" + res.tips().get(0) + ")");
        } catch (NumberFormatException ex) {
            manualAirFryerResultLabel.setText("Enter valid numeric oven temperature and minutes.");
        }
    }

    private void updateNutritionEstimate(boolean allowLiveLookup) {
        if (scaledRecipe == null) {
            return;
        }
        NutritionService.RecipeNutritionSummary summary =
                context.getNutritionService().estimate(scaledRecipe, allowLiveLookup);
        applyNutritionSummary(summary);
    }

    private void runLiveNutritionEnrichmentAsync() {
        if (scaledRecipe == null) {
            return;
        }
        Recipe target = scaledRecipe;
        nutritionMetaLabel.setText("Querying Open Food Facts for unmatched ingredients...");
        Task<NutritionService.RecipeNutritionSummary> task = new Task<>() {
            @Override
            protected NutritionService.RecipeNutritionSummary call() {
                return context.getNutritionService().estimate(target, true);
            }
        };
        task.setOnSucceeded(e -> applyNutritionSummary(task.getValue()));
        task.setOnFailed(e -> nutritionMetaLabel.setText("Open Food Facts unavailable — showing staple estimates."));
        startDaemon(task, "daypulse-off-nutrition");
    }

    private void applyNutritionSummary(NutritionService.RecipeNutritionSummary summary) {
        this.latestNutrition = summary;
        kcalStatLabel.setText(String.format(Locale.ROOT, "%.0f kcal", summary.perServingKcal()));
        proteinStatLabel.setText(String.format(Locale.ROOT, "%.1f g", summary.perServingProteinG()));
        carbsStatLabel.setText(String.format(Locale.ROOT, "%.1f g", summary.perServingCarbsG()));
        fatStatLabel.setText(String.format(Locale.ROOT, "%.1f g", summary.perServingFatG()));
        nutritionMetaLabel.setText(String.format(Locale.ROOT, "Matched %d/%d ingredients (fiber ~%.1fg/srv) · %s",
                summary.matchedCount(), summary.totalCount(), summary.perServingFiberG(), summary.disclaimer()));
        nutritionBreakdownList.setItems(FXCollections.observableArrayList(summary.breakdown()));
    }

    private void addDishToTimeline(Recipe dish) {
        boolean exists = timelineDishes.stream().anyMatch(d -> d.id().equals(dish.id()));
        if (!exists) {
            timelineDishes.add(dish);
        }
        refreshTimelinePlan();
    }

    private void refreshTimelinePlan() {
        timelineDishChipsPane.getChildren().clear();
        for (Recipe dish : timelineDishes) {
            Button removeChip = new Button(dish.title() + " (" + dish.totalMinutes() + "m)");
            removeChip.setGraphic(SvgIcons.sized(SvgIcons.Icon.CLOSE, 11));
            removeChip.setContentDisplay(ContentDisplay.RIGHT);
            removeChip.setGraphicTextGap(5);
            removeChip.getStyleClass().addAll("chip-btn", "chip-mint", "type-12");
            removeChip.setOnAction(e -> {
                timelineDishes.removeIf(d -> d.id().equals(dish.id()));
                refreshTimelinePlan();
            });
            timelineDishChipsPane.getChildren().add(removeChip);
        }
        TimelineScheduler.KitchenTimelinePlan plan = TimelineScheduler.buildSynchronizedPlan(timelineDishes);
        timelineRunner.setPlan(plan);
        refreshTimelineTargetClock();
        lastTickSecMark = -1L;

        if (plan.busyMoments().isEmpty()) {
            busyWarningLabel.setVisible(false);
            busyWarningLabel.setManaged(false);
        } else {
            busyWarningLabel.setText(plan.busyMoments().get(0).displayText());
            busyWarningLabel.setVisible(true);
            busyWarningLabel.setManaged(true);
        }
        updateTimelineUi();
    }

    private void toggleTimelineRunning() {
        if (timelineRunner.getPlan().isEmpty()) {
            timelineStatusLabel.setText("Add at least 1 dish first.");
            return;
        }
        if (timelineRunner.isRunning()) {
            timelineRunner.pause();
            timelineStartBtn.setText("Resume Timeline");
            FrameClock.getInstance().unregister(timelineListener);
        } else {
            if (timelineRunner.currentElapsedSeconds() == 0) {
                timelineStartClock = TimeUtil.nowInZone(
                        context.getClock(), context.getSettings().city().zoneId()).toLocalTime();
            }
            timelineRunner.startOrResume();
            timelineStartBtn.setText("Pause");
            if (moduleVisible && timelineListener != null) {
                FrameClock.getInstance().register(timelineListener);
            }
            processTimelineTick();
        }
        updateTimelineUi();
    }

    private void advanceTimelineForDemo(long addSeconds) {
        if (timelineRunner.getPlan().isEmpty()) {
            return;
        }
        long next = timelineRunner.currentElapsedSeconds() + addSeconds;
        timelineRunner.seekSeconds(next);
        processTimelineTick();
        updateTimelineUi();
    }

    private void setupTimelineLoop() {
        timelineListener = (dt, nowNanos) -> {
            if (!timelineRunner.isRunning()) {
                FrameClock.getInstance().unregister(this.timelineListener);
                return;
            }
            long elapsed = timelineRunner.currentElapsedSeconds();
            if (elapsed != lastTickSecMark) {
                lastTickSecMark = elapsed;
                processTimelineTick();
                updateTimelineUi();
            }
        };
    }

    private void processTimelineTick() {
        List<TimelineScheduler.TimelineAlert> fired = timelineRunner.tick();
        if (!fired.isEmpty()) {
            TimelineScheduler.TimelineAlert latest = fired.get(fired.size() - 1);
            timelineAlertBanner.setText("Kitchen Alert: " + latest.displayText());
            timelineAlertBanner.setVisible(true);
            timelineAlertBanner.setManaged(true);
            playKitchenChimeAndDuck(latest);
        }
        if (!timelineRunner.isRunning() && timelineRunner.currentElapsedSeconds() > 0) {
            timelineStartBtn.setText("Finished");
        }
    }

    private void playKitchenChimeAndDuck(TimelineScheduler.TimelineAlert alert) {
        if (context.getSettings().alertSoundEnabled() && chimeClip != null) {
            try {
                chimeClip.play();
            } catch (Exception ex) {
                LOG.log(Level.FINE, "Kitchen chime playback skipped: " + ex.getMessage(), ex);
            }
        }
        context.getPlayerEngine().duck(0.35, 2200);
        context.getEventBus().publish(new DayPulseEvent.KitchenAlertFired(
                context.getClock().instant(), alert.dishTitle(), alert.instruction()));
    }

    private void refreshTimelineTargetClock() {
        TimelineScheduler.KitchenTimelinePlan plan = timelineRunner.getPlan();
        LocalTime now = TimeUtil.nowInZone(
                context.getClock(), context.getSettings().city().zoneId()).toLocalTime();
        String mode = targetServeTimeCombo != null && targetServeTimeCombo.getValue() != null
                ? targetServeTimeCombo.getValue()
                : "Start now (countdown)";
        int totalMins = Math.max(0, plan.totalDurationMinutes());
        if ("Finish in 30 min".equals(mode)) {
            timelineStartClock = now.plusMinutes(Math.max(0, 30 - totalMins));
        } else if ("Finish in 45 min".equals(mode)) {
            timelineStartClock = now.plusMinutes(Math.max(0, 45 - totalMins));
        } else if ("Finish in 60 min".equals(mode)) {
            timelineStartClock = now.plusMinutes(Math.max(0, 60 - totalMins));
        } else if ("Tonight 7:00 PM".equals(mode)) {
            timelineStartClock = LocalTime.of(19, 0).minusMinutes(totalMins);
        } else if ("Tonight 7:30 PM".equals(mode)) {
            timelineStartClock = LocalTime.of(19, 30).minusMinutes(totalMins);
        } else if ("Tonight 8:00 PM".equals(mode)) {
            timelineStartClock = LocalTime.of(20, 0).minusMinutes(totalMins);
        } else if ("Tonight 8:30 PM".equals(mode)) {
            timelineStartClock = LocalTime.of(20, 30).minusMinutes(totalMins);
        } else {
            timelineStartClock = now;
        }
        updateTimelineUi();
    }

    private void updateTimelineUi() {
        TimelineScheduler.KitchenTimelinePlan plan = timelineRunner.getPlan();
        long elapsedSec = timelineRunner.currentElapsedSeconds();
        timelineCanvas.updateState(plan, elapsedSec, timelineStartClock, context.resolveActiveThemeMode());
        if (plan.isEmpty()) {
            timelineStatusLabel.setText("Add dishes to align finishing times automatically.");
            return;
        }
        Optional<TimelineScheduler.TimelineAlert> next = timelineRunner.getNextUpcomingAlert();
        String nextStr = next.map(a -> {
            long waitSec = Math.max(0L, a.triggerMinute() * 60L - elapsedSec);
            return String.format(Locale.ROOT, "Next alert in %d:%02d — %s (Step %d)",
                    waitSec / 60, waitSec % 60, a.dishTitle(), a.stepNumber());
        }).orElse("All scheduled steps active / complete.");
        timelineStatusLabel.setText(String.format(Locale.ROOT,
                "Elapsed %d:%02d / %d:00 total  ·  %s",
                elapsedSec / 60, elapsedSec % 60, plan.totalDurationMinutes(), nextStr));
    }

    private void loadThumbnailAsync(Recipe recipe) {
        String uri = recipe.imageUrl();
        if (uri == null || uri.isBlank()) {
            thumbView.setImage(null);
            thumbView.setVisible(false);
            return;
        }
        if (recipe.id().equals(loadedThumbId)) {
            return;
        }
        loadedThumbId = recipe.id();
        thumbView.setVisible(false);
        Thread t = new Thread(() -> context.getArtworkCache().loadThumbnail(uri, 152)
                .ifPresent(img -> Platform.runLater(() -> {
                    if (recipe.id().equals(loadedThumbId)) {
                        thumbView.setImage(img);
                        thumbView.setVisible(true);
                    }
                })), "daypulse-recipe-thumb");
        t.setDaemon(true);
        t.start();
    }

    private void initChimeQuietly() {
        try {
            URL url = getClass().getResource("/audio/chime.wav");
            if (url != null) {
                this.chimeClip = new AudioClip(url.toExternalForm());
            }
        } catch (Throwable ex) {
            LOG.log(Level.FINE, "AudioClip unavailable for kitchen chime: " + ex.getMessage(), ex);
        }
    }

    private void cancelActiveFetch() {
        if (activeFetchTask != null) {
            activeFetchTask.cancel(true);
        }
    }

    private static void startDaemon(Task<?> task, String name) {
        Thread t = new Thread(task, name);
        t.setDaemon(true);
        t.start();
    }

    private static List<Recipe> buildOfflineStarterRecipes() {
        Recipe salmon = new Recipe(
                "starter-salmon",
                "Baked Honey Garlic Salmon",
                "Seafood",
                "Homemade",
                "",
                "",
                4,
                8,
                18,
                List.of(
                        IngredientParser.parseLine("1 1/2 lbs salmon fillets"),
                        IngredientParser.parseLine("2 tbsp honey"),
                        IngredientParser.parseLine("2 tbsp butter"),
                        IngredientParser.parseLine("3 cloves garlic"),
                        IngredientParser.parseLine("1 tbsp lemon juice")
                ),
                List.of(
                        RecipeStep.fromInstruction(1, "Preheat oven to 400°F and pat salmon dry."),
                        RecipeStep.fromInstruction(2, "Whisk honey, melted butter, garlic, and lemon juice for 3 minutes."),
                        RecipeStep.fromInstruction(3, "Bake in oven for 15 minutes until flaky.")
                ),
                "Built-in Starter");

        Recipe spinach = new Recipe(
                "starter-spinach",
                "Garlic Butter Sautéed Spinach",
                "Side",
                "Homemade",
                "",
                "",
                4,
                4,
                5,
                List.of(
                        IngredientParser.parseLine("3 cups spinach"),
                        IngredientParser.parseLine("1 tbsp olive oil"),
                        IngredientParser.parseLine("2 cloves garlic"),
                        IngredientParser.parseLine("salt to taste")
                ),
                List.of(
                        RecipeStep.fromInstruction(1, "Rinse spinach and slice garlic for 4 minutes."),
                        RecipeStep.fromInstruction(2, "Sauté in olive oil for 5 minutes until wilted.")
                ),
                "Built-in Starter");
        return List.of(salmon, spinach);
    }
}
