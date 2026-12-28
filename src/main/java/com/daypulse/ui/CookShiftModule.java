package com.daypulse.ui;

import com.daypulse.logic.AppContext;
import com.daypulse.model.Ingredient;
import com.daypulse.logic.IngredientParser;
import com.daypulse.logic.IngredientSubstituter;
import com.daypulse.logic.NutritionService;
import com.daypulse.model.Recipe;
import com.daypulse.logic.RecipeScaler;
import com.daypulse.model.RecipeStep;
import com.daypulse.interfaces.DayPulseEvent;
import com.daypulse.abstracts.DayPulseModule;
import com.daypulse.model.DigestSection;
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
import javafx.scene.control.TextField;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.shape.Rectangle;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.logging.Logger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * CookShift workspace: TheMealDB search + schema.org Recipe URL scraper,
 * fraction/metric scaler, Celsius step instructions, dietary substituter, and Open Food Facts
 * nutrition estimator.
 */
public class CookShiftModule extends DayPulseModule {

    private static final Logger LOG = Logger.getLogger(CookShiftModule.class.getName());
    private static final Pattern FAHRENHEIT_PATTERN =
            Pattern.compile("(?i)\\b(\\d{2,3})\\s*(?:°\\s*|degrees?\\s+)f\\b|\\b(\\d{3})f\\b");
    private static final Pattern CELSIUS_PATTERN =
            Pattern.compile("(?i)\\b(\\d{2,3})\\s*(?:°\\s*|degrees?\\s+)c\\b|\\b(\\d{3})c\\b");

    private final AppContext context;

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

    private record StepRow(int stepNumber, int durationMinutes, String instruction, String tempBadge) {
    }

    private ListView<Ingredient> ingredientListView;
    private VBox substitutionBox;
    private ListView<StepRow> stepsListView;
    private Label stepsTempBadge;

    private Label kcalStatLabel;
    private Label proteinStatLabel;
    private Label carbsStatLabel;
    private Label fatStatLabel;
    private Label nutritionMetaLabel;
    private ListView<NutritionService.IngredientNutrition> nutritionBreakdownList;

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
                "Recipe scaling, conversions, substitutions, and nutrition estimates",
                "chip-mint");
        this.context = context;
        List<Recipe> samples = buildOfflineStarterRecipes();
        if (!samples.isEmpty()) {
            this.baseRecipe = samples.get(0);
            this.scaledRecipe = this.baseRecipe;
        }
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

        List<Recipe> samples = buildOfflineStarterRecipes();
        recipeListView.setItems(FXCollections.observableArrayList(samples));
        loadBaseRecipe(samples.get(0), false);
        return root;
    }

    @Override
    public void onHide() {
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
        String plain = scaledRecipe.title() + " (" + scaledRecipe.servings() + " servings)" + kcalInfo;
        String html = "<p>Active recipe: <strong>" + HtmlEscape.escape(scaledRecipe.title())
                + "</strong> (" + scaledRecipe.servings() + " servings"
                + HtmlEscape.escape(metricUnits ? ", Metric" : ", Imperial") + ")</p>"
                + (!kcalInfo.isEmpty() ? "<p>Nutrition: " + HtmlEscape.escape(kcalInfo.substring(3)) + "</p>" : "");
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
                box.prefWidthProperty().bind(lv.widthProperty().subtract(38));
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
        thumbHolder.getStyleClass().add("cook-thumb-holder");

        recipeTitleLabel = new Label("Select a recipe");
        recipeTitleLabel.getStyleClass().addAll("font-serif", "type-20");
        recipeTitleLabel.setWrapText(true);
        recipeTitleLabel.setMinHeight(Region.USE_PREF_SIZE);

        recipeCategoryChip = new Chip("Starter", "chip-primary", null);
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
        servingsStepper.setDisplayMinWidth(106);
        servingsStepper.setValueFormatter(v -> v + (v == 1 ? " serving" : " servings"));
        servingsStepper.valueProperty().addListener((o, ov, nv) -> applyScaling(nv.intValue(), true));

        unitSegment = new SegmentedControl<>(List.of(
                new SegmentedControl.Segment<>(false, "Imperial"),
                new SegmentedControl.Segment<>(true, "Metric")
        ));
        unitSegment.setAccentTone(ModernSlider.AccentTone.PRIMARY);
        unitSegment.selectedValueProperty().addListener((o, ov, nv) -> {
            if (nv != null) {
                metricUnits = nv;
                applyScaling(servingsStepper.getValue(), false);
            }
        });

        HBox scaleRow = new HBox(10, servingsStepper, unitSegment);
        scaleRow.setAlignment(Pos.CENTER_LEFT);

        heroCard.getChildren().addAll(headRow, scaleRow);
        col.getChildren().addAll(catalogCard, heroCard);
        return col;
    }

    private Card buildRightInspector() {
        Card card = new Card(10);
        HBox.setHgrow(card, Priority.ALWAYS);
        card.setMaxWidth(Double.MAX_VALUE);

        inspectorTabs = new AnimatedTabs();
        inspectorTabs.setAccentTone(ModernSlider.AccentTone.PRIMARY);
        VBox.setVgrow(inspectorTabs, Priority.ALWAYS);

        inspectorTabs.setTabs(List.of(
                buildIngredientsTab(),
                buildStepsTab(),
                buildNutritionTab()
        ));
        card.getChildren().add(inspectorTabs);
        return card;
    }

    private AnimatedTabs.TabSpec buildIngredientsTab() {
        Label hint = new Label("Click any ingredient to view dietary or pantry substitutions scaled to your servings:");
        hint.getStyleClass().addAll("type-12", "text-muted");
        hint.setWrapText(true);

        ingredientListView = new ListView<>();
        ingredientListView.getStyleClass().add("ingredient-list");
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
                    setGraphic(null);
                } else {
                    setText(null);
                    Label nameLbl = new Label(item.displayText());
                    nameLbl.getStyleClass().add("type-13");
                    nameLbl.setWrapText(true);
                    nameLbl.setMaxWidth(Double.MAX_VALUE);
                    HBox.setHgrow(nameLbl, Priority.ALWAYS);

                    HBox row = new HBox(10, nameLbl);
                    row.setAlignment(Pos.CENTER_LEFT);
                    row.getStyleClass().add("ingredient-card");
                    row.prefWidthProperty().bind(lv.widthProperty().subtract(36));

                    boolean hasSwaps = !context.getIngredientSubstituter()
                            .findSubstitutions(item).isEmpty();
                    if (hasSwaps) {
                        Label badge = new Label("Swap tip");
                        badge.getStyleClass().addAll("ingredient-swap-badge", "type-11", "type-semibold");
                        badge.setMinWidth(Region.USE_PREF_SIZE);
                        row.getChildren().add(badge);
                    }
                    setGraphic(row);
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

    private AnimatedTabs.TabSpec buildStepsTab() {
        Label hint = new Label("Follow the step-by-step directions below (temperatures in °C):");
        hint.getStyleClass().addAll("type-12", "text-muted");
        hint.setWrapText(true);
        HBox.setHgrow(hint, Priority.ALWAYS);

        stepsTempBadge = new Label("Stovetop / No oven temp");
        stepsTempBadge.getStyleClass().addAll("cook-step-badge", "type-11", "type-semibold");
        stepsTempBadge.setMinWidth(Region.USE_PREF_SIZE);

        HBox headerRow = new HBox(10, hint, stepsTempBadge);
        headerRow.setAlignment(Pos.CENTER_LEFT);

        stepsListView = new ListView<>();
        stepsListView.getStyleClass().add("ingredient-list");
        stepsListView.setPrefHeight(300);
        stepsListView.setMinHeight(200);
        stepsListView.setPlaceholder(StateBanner.placeholder("No cooking steps loaded."));
        SmoothScroll.attachListView(stepsListView);
        VBox.setVgrow(stepsListView, Priority.ALWAYS);
        stepsListView.setCellFactory(lv -> new ListCell<>() {
            @Override
            protected void updateItem(StepRow item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) {
                    setText(null);
                    setGraphic(null);
                } else {
                    setText(null);
                    Label stepPill = new Label("Step " + item.stepNumber());
                    stepPill.getStyleClass().addAll("cook-step-badge", "type-11", "type-semibold");
                    stepPill.setMinWidth(Region.USE_PREF_SIZE);

                    Region headerSpacer = new Region();
                    HBox.setHgrow(headerSpacer, Priority.ALWAYS);

                    Label timeLbl = new Label("~" + item.durationMinutes() + " min");
                    timeLbl.getStyleClass().addAll("type-11", "text-muted");
                    timeLbl.setMinWidth(Region.USE_PREF_SIZE);

                    HBox headRow = new HBox(8, stepPill);
                    if (item.tempBadge() != null && !item.tempBadge().isBlank()) {
                        Label tempPill = new Label(item.tempBadge());
                        tempPill.getStyleClass().addAll("ingredient-swap-badge", "type-11", "type-semibold");
                        tempPill.setMinWidth(Region.USE_PREF_SIZE);
                        headRow.getChildren().add(tempPill);
                    }
                    headRow.getChildren().addAll(headerSpacer, timeLbl);
                    headRow.setAlignment(Pos.CENTER_LEFT);

                    Label bodyLbl = new Label(item.instruction());
                    bodyLbl.getStyleClass().add("type-13");
                    bodyLbl.setWrapText(true);
                    bodyLbl.setMaxWidth(Double.MAX_VALUE);

                    VBox card = new VBox(8, headRow, bodyLbl);
                    card.getStyleClass().add("ingredient-card");
                    card.prefWidthProperty().bind(lv.widthProperty().subtract(36));
                    setGraphic(card);
                }
            }
        });

        VBox content = new VBox(10, headerRow, stepsListView);
        content.setPadding(new Insets(10, 0, 0, 0));
        return new AnimatedTabs.TabSpec("steps", "Steps", content);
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
        enrichBtn.setMinWidth(Region.USE_PREF_SIZE);
        enrichBtn.setOnAction(e -> runLiveNutritionEnrichmentAsync());

        nutritionMetaLabel = new Label(NutritionService.ATTRIBUTION_DISCLAIMER);
        nutritionMetaLabel.getStyleClass().addAll("type-12", "text-muted");
        nutritionMetaLabel.setWrapText(true);

        nutritionBreakdownList = new ListView<>();
        nutritionBreakdownList.getStyleClass().add("ingredient-list");
        nutritionBreakdownList.setPrefHeight(260);
        nutritionBreakdownList.setMinHeight(160);
        nutritionBreakdownList.setPlaceholder(StateBanner.placeholder("Select a recipe to view nutrition estimates."));
        SmoothScroll.attachListView(nutritionBreakdownList);
        VBox.setVgrow(nutritionBreakdownList, Priority.ALWAYS);
        nutritionBreakdownList.setCellFactory(lv -> new ListCell<>() {
            @Override
            protected void updateItem(NutritionService.IngredientNutrition item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) {
                    setText(null);
                    setGraphic(null);
                } else {
                    setText(null);
                    String nameText = item.estimatedGrams() > 0
                            ? String.format(Locale.ROOT, "%s (~%.0fg)", item.ingredientDisplay(), item.estimatedGrams())
                            : item.ingredientDisplay();
                    Label nameLbl = new Label(nameText);
                    nameLbl.getStyleClass().addAll("type-13", "type-semibold");
                    nameLbl.setWrapText(true);
                    nameLbl.setMaxWidth(Double.MAX_VALUE);
                    HBox.setHgrow(nameLbl, Priority.ALWAYS);

                    Label sourceBadge = new Label(item.sourceTag());
                    sourceBadge.getStyleClass().addAll("ingredient-swap-badge", "type-11");
                    sourceBadge.setMinWidth(Region.USE_PREF_SIZE);

                    HBox topRow = new HBox(8, nameLbl, sourceBadge);
                    topRow.setAlignment(Pos.CENTER_LEFT);

                    String macroText = item.estimatedGrams() > 0
                            ? String.format(Locale.ROOT, "%.0f kcal  ·  P %.1fg  ·  C %.1fg  ·  F %.1fg",
                            item.kcal(), item.proteinGrams(), item.carbsGrams(), item.fatGrams())
                            : "Not matched in staple nutrition table — click Enrich above to search Open Food Facts.";
                    Label macroLbl = new Label(macroText);
                    macroLbl.getStyleClass().addAll("type-12", "text-muted");
                    macroLbl.setWrapText(true);

                    VBox card = new VBox(4, topRow, macroLbl);
                    card.getStyleClass().add("ingredient-card");
                    card.prefWidthProperty().bind(lv.widthProperty().subtract(36));
                    setGraphic(card);
                }
            }
        });

        VBox content = new VBox(10, macroRow, enrichBtn, nutritionMetaLabel, nutritionBreakdownList);
        content.setPadding(new Insets(10, 0, 0, 0));
        return new AnimatedTabs.TabSpec("nutrition", "Nutrition (Est.)", content);
    }

    private VBox statTile(String label, Label valueLabel) {
        VBox box = new VBox(2);
        box.setMinWidth(0);
        box.getStyleClass().add("glass-card-subtle");
        HBox.setHgrow(box, Priority.ALWAYS);
        valueLabel.getStyleClass().addAll("font-serif", "type-20");
        valueLabel.setMinWidth(Region.USE_PREF_SIZE);
        Label caption = new Label(label);
        caption.getStyleClass().addAll("type-12", "text-muted");
        caption.setMinWidth(Region.USE_PREF_SIZE);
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
        Task<Recipe> task = new Task<>() {
            @Override
            protected Recipe call() throws Exception {
                return context.getMealDbRecipeSource().randomRecipe();
            }
        };
        activeFetchTask = task;
        task.setOnSucceeded(e -> {
            if (task != activeFetchTask) {
                return;
            }
            Recipe r = task.getValue();
            if (r != null) {
                recipeListView.setItems(FXCollections.observableArrayList(r));
                recipeListView.getSelectionModel().select(0);
                searchStatusLabel.setText("Loaded random meal: " + r.title());
            } else {
                searchStatusLabel.setText("No random recipe returned by TheMealDB.");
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
        Task<Recipe> task = new Task<>() {
            @Override
            protected Recipe call() throws Exception {
                return context.getRecipeScraper().findByIdOrUrl(url);
            }
        };
        activeFetchTask = task;
        task.setOnSucceeded(e -> {
            if (task != activeFetchTask) {
                return;
            }
            Recipe r = task.getValue();
            if (r != null) {
                List<Recipe> current = new ArrayList<>(recipeListView.getItems());
                current.add(0, r);
                recipeListView.setItems(FXCollections.observableArrayList(current));
                recipeListView.getSelectionModel().select(0);
                searchStatusLabel.setText("Extracted '" + r.title() + "' (" + r.ingredients().size() + " ingredients).");
            } else {
                searchStatusLabel.setText("No recipe metadata found on that page.");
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
        if (!recipe.ingredients().isEmpty()) {
            ingredientListView.getSelectionModel().select(0);
            showSubstitutionsFor(scaledRecipe.ingredients().get(0));
        }
        loadThumbnailAsync(recipe);
    }

    private void applyScaling(int targetServings, boolean publishEvent) {
        if (baseRecipe == null) {
            return;
        }
        int previousIndex = ingredientListView.getSelectionModel().getSelectedIndex();
        this.scaledRecipe = RecipeScaler.scale(baseRecipe, targetServings, metricUnits);
        recipeTitleLabel.setText(scaledRecipe.title());
        recipeCategoryChip.setText(scaledRecipe.category().isBlank() ? "Dish" : scaledRecipe.category());
        recipeAttributionChip.setText(scaledRecipe.attribution());
        recipeTimeLabel.setText(String.format(Locale.ROOT, "Prep %dm  ·  Cook %dm  ·  Total %dm",
                scaledRecipe.prepMinutes(), scaledRecipe.cookMinutes(), scaledRecipe.totalMinutes()));

        ingredientListView.setItems(FXCollections.observableArrayList(scaledRecipe.ingredients()));
        if (!scaledRecipe.ingredients().isEmpty()) {
            int safeIndex = previousIndex >= 0 && previousIndex < scaledRecipe.ingredients().size()
                    ? previousIndex : 0;
            ingredientListView.getSelectionModel().select(safeIndex);
            showSubstitutionsFor(scaledRecipe.ingredients().get(safeIndex));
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
        List<StepRow> rows = new ArrayList<>();
        Integer latestTempC = null;
        for (RecipeStep step : scaledRecipe.steps()) {
            String tempBadge = null;
            if (step.ovenTempValue() != null) {
                int c = toCelsiusRounded(step.ovenTempValue(), step.celsius());
                latestTempC = c;
                tempBadge = c + " °C";
            }
            String normalizedInstruction = formatStepInstructionCelsius(step.instruction());
            rows.add(new StepRow(step.stepNumber(), step.durationMinutes(), normalizedInstruction, tempBadge));
        }
        if (stepsTempBadge != null) {
            stepsTempBadge.setText(latestTempC != null
                    ? "Oven: " + latestTempC + " °C"
                    : "Stovetop / No oven temp");
        }
        stepsListView.setItems(FXCollections.observableArrayList(rows));
    }

    private static int toCelsiusRounded(double tempValue, boolean alreadyCelsius) {
        if (alreadyCelsius) {
            return (int) Math.round(tempValue);
        }
        double rawC = (tempValue - 32.0) * 5.0 / 9.0;
        return (int) (Math.round(rawC / 5.0) * 5L);
    }

    private static String formatStepInstructionCelsius(String instruction) {
        if (instruction == null || instruction.isBlank()) {
            return "";
        }
        Matcher fMatcher = FAHRENHEIT_PATTERN.matcher(instruction);
        StringBuilder sb = new StringBuilder();
        while (fMatcher.find()) {
            String digits = fMatcher.group(1) != null ? fMatcher.group(1) : fMatcher.group(2);
            double rawF = Double.parseDouble(digits);
            int tempC = toCelsiusRounded(rawF, false);
            fMatcher.appendReplacement(sb, Matcher.quoteReplacement(tempC + " °C"));
        }
        fMatcher.appendTail(sb);

        Matcher cMatcher = CELSIUS_PATTERN.matcher(sb.toString());
        StringBuilder clean = new StringBuilder();
        while (cMatcher.find()) {
            String digits = cMatcher.group(1) != null ? cMatcher.group(1) : cMatcher.group(2);
            cMatcher.appendReplacement(clean, Matcher.quoteReplacement(digits + " °C"));
        }
        cMatcher.appendTail(clean);
        return clean.toString();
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
        Thread t = new Thread(() -> {
            Image img = context.getArtworkCache().loadThumbnail(uri, 152);
            if (img != null) {
                Platform.runLater(() -> {
                    if (recipe.id().equals(loadedThumbId)) {
                        thumbView.setImage(img);
                        thumbView.setVisible(true);
                    }
                });
            }
        }, "daypulse-recipe-thumb");
        t.setDaemon(true);
        t.start();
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
                        RecipeStep.fromInstruction(1, "Preheat oven to 200 °C and pat salmon dry."),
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

    public Recipe getActiveRecipe() {
        return scaledRecipe;
    }

    public NutritionService.RecipeNutritionSummary getLatestNutrition() {
        return latestNutrition;
    }

    public boolean isMetricUnits() {
        return metricUnits;
    }

    public String getActiveTabTitle() {
        if (inspectorTabs == null) {
            return "Ingredients & Swaps";
        }
        int idx = inspectorTabs.getSelectedIndex();
        List<AnimatedTabs.TabSpec> tabs = inspectorTabs.getTabs();
        if (idx >= 0 && idx < tabs.size()) {
            return tabs.get(idx).label();
        }
        return "Ingredients & Swaps";
    }

    public List<String> getFormattedCelsiusSteps() {
        if (scaledRecipe == null || scaledRecipe.steps() == null) {
            return List.of();
        }
        List<String> out = new ArrayList<>();
        List<RecipeStep> steps = scaledRecipe.steps();
        for (int i = 0; i < steps.size(); i++) {
            RecipeStep s = steps.get(i);
            String cleaned = formatStepInstructionCelsius(s.instruction());
            out.add("Step " + s.stepNumber()
                    + (s.durationMinutes() > 0 ? " (~" + s.durationMinutes() + " min)" : "")
                    + ": " + cleaned);
        }
        return List.copyOf(out);
    }
}
