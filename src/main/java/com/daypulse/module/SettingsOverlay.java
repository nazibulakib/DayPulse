package com.daypulse.module;

import com.daypulse.app.AppContext;
import com.daypulse.core.CityLocation;
import com.daypulse.core.Settings;
import com.daypulse.core.TemperatureUnit;
import com.daypulse.core.ThemePreference;
import com.daypulse.core.TimeFormat;
import com.daypulse.ui.Motion;
import com.daypulse.ui.MotionTokens;
import com.daypulse.ui.controls.IconButton;
import com.daypulse.ui.controls.ModernComboBox;
import com.daypulse.ui.controls.ModernSlider;
import com.daypulse.ui.controls.RangeSlider;
import com.daypulse.ui.controls.SegmentedControl;
import com.daypulse.ui.controls.SmoothScroll;
import com.daypulse.ui.controls.SvgIcons;
import com.daypulse.ui.controls.ToggleSwitch;
import javafx.animation.FadeTransition;
import javafx.collections.FXCollections;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TextField;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.util.Duration;

import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * Preferences modal covering profile, city, units, time/bedtime, caffeine half-life,
 * theme, text scale (90-130%), Reduce Motion, alert sounds, cache clearing, and Data Sources attribution.
 */
public class SettingsOverlay extends StackPane {

    private final AppContext context;
    private final Consumer<String> toastNotifier;

    private final TextField nameField = new TextField();
    private final ComboBox<CityLocation> cityCombo = new ModernComboBox<>();
    private final SegmentedControl<TemperatureUnit> unitSegment = new SegmentedControl<>(List.of(
            new SegmentedControl.Segment<>(TemperatureUnit.CELSIUS, "°C"),
            new SegmentedControl.Segment<>(TemperatureUnit.FAHRENHEIT, "°F")
    ));
    private final ComboBox<TimeFormat> timeFormatCombo = new ModernComboBox<>();
    private final SegmentedControl<ThemePreference> themeSegment = new SegmentedControl<>(List.of(
            new SegmentedControl.Segment<>(ThemePreference.AUTO, "Auto", SvgIcons.Icon.SPARKLES),
            new SegmentedControl.Segment<>(ThemePreference.DARK, "Dark", SvgIcons.Icon.MOON),
            new SegmentedControl.Segment<>(ThemePreference.LIGHT, "Light", SvgIcons.Icon.SUN)
    ));
    private final ComboBox<LocalTime> bedtimeCombo = new ModernComboBox<>();
    private final ModernSlider halfLifeSlider = new ModernSlider(3.0, 8.0, 5.0);
    private final Label halfLifeValue = new Label("5.0 h");
    private final ModernSlider textScaleSlider = new ModernSlider(90, 130, 100);
    private final Label textScaleValue = new Label("100%");
    private final RangeSlider comfortRangeSlider = new RangeSlider(5, 38, 18, 27);
    private final Label comfortRangeValue = new Label("18°C – 27°C");
    private final ToggleSwitch reduceMotionCheck = new ToggleSwitch("Reduce Motion (disables sky particles & parallax)");
    private final ToggleSwitch alertSoundCheck = new ToggleSwitch("Play soft chime for timer and kitchen alerts");

    private boolean open = false;

    public SettingsOverlay(AppContext context, Consumer<String> toastNotifier) {
        this.context = context;
        this.toastNotifier = toastNotifier;

        setVisible(false);
        setManaged(false);
        setPickOnBounds(true);

        Region scrim = new Region();
        scrim.getStyleClass().add("scrim");
        scrim.setOnMouseClicked(e -> close());

        VBox modal = buildModal();
        getChildren().addAll(scrim, modal);
    }

    public boolean isOpen() {
        return open;
    }

    public void open() {
        if (open) {
            return;
        }
        loadCurrentValues();
        open = true;
        setVisible(true);
        setManaged(true);
        setOpacity(0);
        FadeTransition fade = new FadeTransition(
                context.getMotionSettings().isReduceMotion() ? Duration.millis(70) : MotionTokens.FAST,
                this);
        fade.setToValue(1.0);
        fade.play();
    }

    public void close() {
        if (!open) {
            return;
        }
        open = false;
        FadeTransition fade = new FadeTransition(
                context.getMotionSettings().isReduceMotion() ? Duration.millis(70) : MotionTokens.FAST,
                this);
        fade.setToValue(0.0);
        fade.setOnFinished(e -> {
            setVisible(false);
            setManaged(false);
        });
        fade.play();
    }

    private VBox buildModal() {
        VBox modal = new VBox(10);
        modal.setMaxWidth(620);
        modal.maxHeightProperty().bind(heightProperty().subtract(40));
        modal.setMinHeight(0);
        modal.getStyleClass().addAll("modal-card", "elevation-3");

        HBox header = new HBox(12);
        header.setAlignment(Pos.CENTER_LEFT);
        Label title = new Label("Settings");
        title.getStyleClass().addAll("font-serif", "type-28");
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        IconButton closeBtn = new IconButton(SvgIcons.Icon.CLOSE, "Close Settings", "Close (Esc)");
        closeBtn.setOnAction(e -> close());
        header.getChildren().addAll(title, spacer, closeBtn);

        VBox form = new VBox(12);
        form.setPadding(new Insets(2, 10, 6, 2));

        nameField.getStyleClass().add("dp-field");
        nameField.setPromptText("Your name");

        cityCombo.setMaxWidth(Double.MAX_VALUE);
        cityCombo.setItems(FXCollections.observableArrayList(CityLocation.PRESETS));

        unitSegment.setAccentTone(ModernSlider.AccentTone.AMBER);
        timeFormatCombo.setMaxWidth(Double.MAX_VALUE);
        timeFormatCombo.setItems(FXCollections.observableArrayList(TimeFormat.values()));

        themeSegment.setAccentTone(ModernSlider.AccentTone.BLUE);

        bedtimeCombo.setMaxWidth(Double.MAX_VALUE);
        bedtimeCombo.setItems(FXCollections.observableArrayList(buildBedtimeOptions()));

        halfLifeSlider.setAccentTone(ModernSlider.AccentTone.VIOLET);
        halfLifeSlider.setMajorTickUnit(1.0);
        halfLifeSlider.setMinorTickCount(1);
        halfLifeSlider.setSnapToTicks(true);
        halfLifeSlider.setShowTickMarks(true);
        halfLifeSlider.setValueSuffix(" h");
        halfLifeSlider.valueProperty().addListener((o, ov, nv) ->
                halfLifeValue.setText(String.format("%.1f h", Math.round(nv.doubleValue() * 2.0) / 2.0)));
        HBox halfLifeRow = new HBox(12, halfLifeSlider, halfLifeValue);
        HBox.setHgrow(halfLifeSlider, Priority.ALWAYS);
        halfLifeRow.setAlignment(Pos.CENTER_LEFT);

        textScaleSlider.setAccentTone(ModernSlider.AccentTone.AMBER);
        textScaleSlider.setMajorTickUnit(10);
        textScaleSlider.setMinorTickCount(1);
        textScaleSlider.setSnapToTicks(true);
        textScaleSlider.setShowTickMarks(true);
        textScaleSlider.setValueSuffix("%");
        textScaleSlider.valueProperty().addListener((o, ov, nv) ->
                textScaleValue.setText((Math.round(nv.doubleValue() / 5.0) * 5) + "%"));
        HBox scaleRow = new HBox(12, textScaleSlider, textScaleValue);
        HBox.setHgrow(textScaleSlider, Priority.ALWAYS);
        scaleRow.setAlignment(Pos.CENTER_LEFT);

        comfortRangeSlider.setAccentTone(ModernSlider.AccentTone.CORAL);
        comfortRangeSlider.setMinGap(2.0);
        comfortRangeSlider.setSnapStep(1.0);
        comfortRangeSlider.setUnitSuffix(" °C");
        comfortRangeSlider.lowValueProperty().addListener((o, ov, nv) -> updateComfortRangeReadout());
        comfortRangeSlider.highValueProperty().addListener((o, ov, nv) -> updateComfortRangeReadout());
        unitSegment.selectedValueProperty().addListener((o, ov, nv) -> updateComfortRangeReadout());
        HBox comfortRow = new HBox(12, comfortRangeSlider, comfortRangeValue);
        HBox.setHgrow(comfortRangeSlider, Priority.ALWAYS);
        comfortRow.setAlignment(Pos.CENTER_LEFT);

        reduceMotionCheck.setAccentTone(ModernSlider.AccentTone.VIOLET);
        alertSoundCheck.setAccentTone(ModernSlider.AccentTone.MINT);

        Button clearCacheBtn = new Button("Clear Cached Data");
        clearCacheBtn.getStyleClass().add("dp-secondary-btn");
        clearCacheBtn.setMinWidth(Region.USE_PREF_SIZE);
        clearCacheBtn.setOnAction(e -> {
            int cleared = context.clearAllCaches();
            toastNotifier.accept("Cleared " + cleared + " cached file(s)");
        });

        VBox aboutBox = new VBox(4);
        aboutBox.getStyleClass().add("glass-card-subtle");
        Label aboutTitle = new Label("About & Data Sources (No API Keys Needed)");
        aboutTitle.getStyleClass().add("type-14");
        Label aboutBody = new Label(
                "DayPulse stores all preferences, favorites, quick-tune presets, radio history, and caches locally in ~/.daypulse/. "
                        + "Zero API keys required. Data sources: Open-Meteo.com (CC BY 4.0), Radio Browser API, "
                        + "TheMealDB (API v1), Open Food Facts (ODbL), Wikimedia REST API (CC BY-SA 4.0), and curated RSS feeds.");
        aboutBody.getStyleClass().addAll("type-12", "text-muted");
        aboutBody.setWrapText(true);
        aboutBox.getChildren().addAll(aboutTitle, aboutBody);

        form.getChildren().addAll(
                labeled("Name", nameField),
                twoColumn(labeled("Home City", cityCombo), labeled("Theme", themeSegment)),
                twoColumn(labeled("Units", unitSegment), labeled("Clock Format", timeFormatCombo)),
                twoColumn(labeled("Target Bedtime", bedtimeCombo), labeled("Caffeine Half-life (3-8 h)", halfLifeRow)),
                labeled("Comfortable Outdoor Temperature Range", comfortRow),
                labeled("Text Size (90-130%)", scaleRow),
                reduceMotionCheck,
                alertSoundCheck,
                divider(),
                aboutBox
        );

        ScrollPane scroller = new ScrollPane(form);
        scroller.setFitToWidth(true);
        scroller.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        scroller.setMinHeight(0);
        SmoothScroll.attach(scroller);
        VBox.setVgrow(scroller, Priority.ALWAYS);

        Region bottomSpacer = new Region();
        HBox.setHgrow(bottomSpacer, Priority.ALWAYS);
        Button cancelBtn = new Button("Cancel");
        cancelBtn.getStyleClass().add("dp-secondary-btn");
        cancelBtn.setMinWidth(Region.USE_PREF_SIZE);
        cancelBtn.setOnAction(e -> close());
        Button saveBtn = new Button("Save Preferences");
        saveBtn.getStyleClass().add("dp-primary-btn");
        saveBtn.setMinWidth(Region.USE_PREF_SIZE);
        saveBtn.setOnAction(e -> saveAndClose());
        HBox footer = new HBox(10, clearCacheBtn, bottomSpacer, cancelBtn, saveBtn);
        footer.setPadding(new Insets(4, 0, 0, 0));
        footer.setAlignment(Pos.CENTER_LEFT);

        modal.getChildren().addAll(header, scroller, footer);
        return modal;
    }

    private void loadCurrentValues() {
        Settings s = context.getSettings();
        nameField.setText(s.userName());
        cityCombo.setValue(s.city());
        unitSegment.setSelectedValue(s.temperatureUnit());
        timeFormatCombo.setValue(s.timeFormat());
        themeSegment.setSelectedValue(s.themePreference());
        bedtimeCombo.setValue(s.bedtime());
        halfLifeSlider.setValue(s.caffeineHalfLifeHours());
        halfLifeValue.setText(String.format("%.1f h", s.caffeineHalfLifeHours()));
        comfortRangeSlider.setRange(s.comfortMinC(), s.comfortMaxC());
        updateComfortRangeReadout();
        textScaleSlider.setValue(s.textScalePercent());
        textScaleValue.setText(s.textScalePercent() + "%");
        reduceMotionCheck.setSelected(s.reduceMotion());
        alertSoundCheck.setSelected(s.alertSoundEnabled());
    }

    private void updateComfortRangeReadout() {
        TemperatureUnit unit = unitSegment.getSelectedValue() != null
                ? unitSegment.getSelectedValue() : TemperatureUnit.CELSIUS;
        double lowDisp = unit.formatValue(comfortRangeSlider.getLowValue());
        double highDisp = unit.formatValue(comfortRangeSlider.getHighValue());
        comfortRangeValue.setText(Math.round(lowDisp) + "–" + Math.round(highDisp) + " " + unit.getSymbol());
    }

    private void saveAndClose() {
        Settings prev = context.getSettings();
        double halfLife = Math.round(halfLifeSlider.getValue() * 2.0) / 2.0;
        int textScale = (int) (Math.round(textScaleSlider.getValue() / 5.0) * 5);

        Settings updated = new Settings(
                nameField.getText(),
                cityCombo.getValue() != null ? cityCombo.getValue() : prev.city(),
                unitSegment.getSelectedValue() != null ? unitSegment.getSelectedValue() : prev.temperatureUnit(),
                timeFormatCombo.getValue() != null ? timeFormatCombo.getValue() : prev.timeFormat(),
                themeSegment.getSelectedValue() != null ? themeSegment.getSelectedValue() : prev.themePreference(),
                bedtimeCombo.getValue() != null ? bedtimeCombo.getValue() : prev.bedtime(),
                halfLife,
                textScale,
                reduceMotionCheck.isSelected(),
                alertSoundCheck.isSelected(),
                true,
                comfortRangeSlider.getLowValue(),
                comfortRangeSlider.getHighValue());
        context.updateSettings(updated);
        toastNotifier.accept("Preferences saved");
        close();
    }

    private static List<LocalTime> buildBedtimeOptions() {
        List<LocalTime> list = new ArrayList<>();
        for (int hour = 20; hour <= 23; hour++) {
            list.add(LocalTime.of(hour, 0));
            list.add(LocalTime.of(hour, 30));
        }
        list.add(LocalTime.of(0, 0));
        list.add(LocalTime.of(0, 30));
        list.add(LocalTime.of(1, 0));
        return list;
    }

    private static VBox labeled(String title, Node control) {
        Label label = new Label(title);
        label.getStyleClass().addAll("type-12", "text-muted");
        return new VBox(5, label, control);
    }

    private static HBox twoColumn(Node left, Node right) {
        HBox row = new HBox(12, left, right);
        HBox.setHgrow(left, Priority.ALWAYS);
        HBox.setHgrow(right, Priority.ALWAYS);
        if (left instanceof Region r) {
            r.setMaxWidth(Double.MAX_VALUE);
        }
        if (right instanceof Region r) {
            r.setMaxWidth(Double.MAX_VALUE);
        }
        return row;
    }

    private static Region divider() {
        Region line = new Region();
        line.getStyleClass().add("dp-divider");
        return line;
    }
}
