package com.daypulse.module;

import com.daypulse.app.AppContext;
import com.daypulse.core.CityLocation;
import com.daypulse.core.Settings;
import com.daypulse.core.TemperatureUnit;
import com.daypulse.core.ThemePreference;
import com.daypulse.ui.Chip;
import com.daypulse.ui.Motion;
import com.daypulse.ui.MotionTokens;
import com.daypulse.ui.controls.ModernComboBox;
import com.daypulse.ui.controls.ModernSlider;
import com.daypulse.ui.controls.SegmentedControl;
import com.daypulse.ui.controls.SvgIcons;
import javafx.animation.FadeTransition;
import javafx.collections.FXCollections;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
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
    private final ComboBox<CityLocation> cityCombo = new ModernComboBox<>();
    private final SegmentedControl<TemperatureUnit> unitSegment = new SegmentedControl<>(List.of(
            new SegmentedControl.Segment<>(TemperatureUnit.CELSIUS, "Celsius (°C)"),
            new SegmentedControl.Segment<>(TemperatureUnit.FAHRENHEIT, "Fahrenheit (°F)")
    ));
    private final SegmentedControl<ThemePreference> themeSegment = new SegmentedControl<>(List.of(
            new SegmentedControl.Segment<>(ThemePreference.AUTO, "Auto", SvgIcons.Icon.SPARKLES),
            new SegmentedControl.Segment<>(ThemePreference.DARK, "Dark", SvgIcons.Icon.MOON),
            new SegmentedControl.Segment<>(ThemePreference.LIGHT, "Light", SvgIcons.Icon.SUN)
    ));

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
        unitSegment.setSelectedValue(current.temperatureUnit());
        themeSegment.setSelectedValue(current.themePreference());

        setVisible(true);
        setManaged(true);
        Motion.pop(this);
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
        cityCombo.setItems(FXCollections.observableArrayList(CityLocation.PRESETS));
        cityCombo.setValue(CityLocation.DHAKA);

        unitSegment.setAccentTone(ModernSlider.AccentTone.AMBER);
        unitSegment.setSelectedValue(TemperatureUnit.CELSIUS);

        themeSegment.setAccentTone(ModernSlider.AccentTone.BLUE);
        themeSegment.setSelectedValue(ThemePreference.AUTO);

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
                fieldBlock("Temperature Units", unitSegment),
                fieldBlock("Theme", themeSegment),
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
        TemperatureUnit chosenUnit = unitSegment.getSelectedValue() != null
                ? unitSegment.getSelectedValue() : TemperatureUnit.CELSIUS;
        ThemePreference chosenTheme = themeSegment.getSelectedValue() != null
                ? themeSegment.getSelectedValue() : ThemePreference.AUTO;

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
