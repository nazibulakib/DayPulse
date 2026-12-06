package com.daypulse.module;

import com.daypulse.app.AppContext;
import com.daypulse.core.CityLocation;
import com.daypulse.core.Settings;
import com.daypulse.core.TemperatureUnit;
import com.daypulse.core.ThemePreference;
import com.daypulse.ui.Chip;
import com.daypulse.ui.MotionTokens;
import javafx.animation.FadeTransition;
import javafx.collections.FXCollections;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.RadioButton;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleGroup;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.util.Duration;

import java.util.List;
import java.util.Locale;

/**
 * Calm first-run onboarding modal capturing user name, default city, temperature units,
 * and theme preference without blocking startup.
 */
public class OnboardingOverlay extends StackPane {

    private final AppContext context;
    private final Runnable onCompleted;

    private final TextField nameField = new TextField();
    private final TextField cityFilterField = new TextField();
    private final ComboBox<CityLocation> cityCombo = new ComboBox<>();
    private final RadioButton celsiusBtn = new RadioButton("Celsius (°C)");
    private final RadioButton fahrenheitBtn = new RadioButton("Fahrenheit (°F)");
    private final ComboBox<ThemePreference> themeCombo = new ComboBox<>();

    public OnboardingOverlay(AppContext context, Runnable onCompleted) {
        this.context = context;
        this.onCompleted = onCompleted;

        setVisible(false);
        setManaged(false);
        setPickOnBounds(true);

        Region scrim = new Region();
        scrim.getStyleClass().add("scrim");

        VBox card = buildCard();
        getChildren().addAll(scrim, card);
    }

    public void show() {
        Settings current = context.getSettings();
        nameField.setText(current.userName());
        cityFilterField.clear();
        cityCombo.setItems(FXCollections.observableArrayList(CityLocation.PRESETS));
        cityCombo.setValue(current.city());
        celsiusBtn.setSelected(current.temperatureUnit() == TemperatureUnit.CELSIUS);
        fahrenheitBtn.setSelected(current.temperatureUnit() == TemperatureUnit.FAHRENHEIT);
        themeCombo.setValue(current.themePreference());

        setVisible(true);
        setManaged(true);
        setOpacity(0);
        FadeTransition fade = new FadeTransition(
                context.getMotionSettings().isReduceMotion() ? Duration.millis(80) : MotionTokens.BASE,
                this);
        fade.setToValue(1.0);
        fade.play();
    }

    private VBox buildCard() {
        VBox card = new VBox(12);
        card.setMaxWidth(500);
        card.setMaxHeight(USE_PREF_SIZE);
        card.getStyleClass().add("modal-card");

        Chip welcomeChip = new Chip("Welcome to DayPulse", "chip-amber", null);
        welcomeChip.setMinWidth(USE_PREF_SIZE);
        welcomeChip.setMaxWidth(USE_PREF_SIZE);
        Label title = new Label("Set up your daily rhythm");
        title.getStyleClass().addAll("font-serif", "type-28");
        Label subtitle = new Label("Everything stays local in ~/.daypulse/. You can change these anytime in Settings.");
        subtitle.getStyleClass().addAll("type-14", "text-muted");
        subtitle.setWrapText(true);

        nameField.setPromptText("Your name (optional)");
        nameField.getStyleClass().add("dp-field");

        cityFilterField.setPromptText("Filter preset cities (e.g. Dhaka, Tokyo, London)...");
        cityFilterField.getStyleClass().add("dp-field");
        cityFilterField.textProperty().addListener((obs, o, query) -> filterCities(query));

        cityCombo.setMaxWidth(Double.MAX_VALUE);
        cityCombo.getStyleClass().add("dp-combo");
        cityCombo.setItems(FXCollections.observableArrayList(CityLocation.PRESETS));
        cityCombo.setValue(CityLocation.DHAKA);

        ToggleGroup unitGroup = new ToggleGroup();
        celsiusBtn.setToggleGroup(unitGroup);
        fahrenheitBtn.setToggleGroup(unitGroup);
        celsiusBtn.setSelected(true);
        HBox unitRow = new HBox(18, celsiusBtn, fahrenheitBtn);
        unitRow.setAlignment(Pos.CENTER_LEFT);

        themeCombo.setMaxWidth(Double.MAX_VALUE);
        themeCombo.getStyleClass().add("dp-combo");
        themeCombo.setItems(FXCollections.observableArrayList(ThemePreference.values()));
        themeCombo.setValue(ThemePreference.AUTO);

        Button startBtn = new Button("Enter DayPulse");
        startBtn.getStyleClass().add("dp-primary-btn");
        startBtn.setOnAction(e -> finishOnboarding());
        MotionTokens.installPressScale(startBtn, context.getMotionSettings()::isReduceMotion);

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        HBox actions = new HBox(12, spacer, startBtn);
        actions.setPadding(new Insets(8, 0, 0, 0));

        card.getChildren().addAll(
                welcomeChip,
                title,
                subtitle,
                fieldBlock("Name", nameField),
                fieldBlock("Home City", new VBox(8, cityFilterField, cityCombo)),
                fieldBlock("Temperature Units", unitRow),
                fieldBlock("Theme", themeCombo),
                actions
        );
        return card;
    }

    private VBox fieldBlock(String labelText, javafx.scene.Node control) {
        Label label = new Label(labelText);
        label.getStyleClass().addAll("type-12", "text-muted");
        return new VBox(6, label, control);
    }

    private void filterCities(String query) {
        String q = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        List<CityLocation> matches = CityLocation.PRESETS.stream()
                .filter(c -> q.isEmpty() || c.displayLabel().toLowerCase(Locale.ROOT).contains(q))
                .toList();
        if (matches.isEmpty()) {
            cityCombo.setItems(FXCollections.observableArrayList(CityLocation.PRESETS));
        } else {
            cityCombo.setItems(FXCollections.observableArrayList(matches));
            cityCombo.setValue(matches.get(0));
        }
    }

    private void finishOnboarding() {
        Settings current = context.getSettings();
        CityLocation chosenCity = cityCombo.getValue() != null ? cityCombo.getValue() : CityLocation.DHAKA;
        TemperatureUnit chosenUnit = fahrenheitBtn.isSelected() ? TemperatureUnit.FAHRENHEIT : TemperatureUnit.CELSIUS;
        ThemePreference chosenTheme = themeCombo.getValue() != null ? themeCombo.getValue() : ThemePreference.AUTO;

        Settings updated = new Settings(
                nameField.getText(),
                chosenCity,
                chosenUnit,
                current.timeFormat(),
                chosenTheme,
                current.bedtime(),
                current.caffeineHalfLifeHours(),
                current.textScalePercent(),
                current.reduceMotion(),
                current.alertSoundEnabled(),
                true);
        context.updateSettings(updated);

        FadeTransition fadeOut = new FadeTransition(
                context.getMotionSettings().isReduceMotion() ? Duration.millis(80) : MotionTokens.FAST,
                this);
        fadeOut.setToValue(0.0);
        fadeOut.setOnFinished(e -> {
            setVisible(false);
            setManaged(false);
            onCompleted.run();
        });
        fadeOut.play();
    }
}
