package com.daypulse.module;

import com.daypulse.app.AppContext;
import com.daypulse.core.DemoOverrides;
import com.daypulse.core.DemoOverrides.AqiOverride;
import com.daypulse.core.DemoOverrides.TimeOfDayOverride;
import com.daypulse.core.DemoOverrides.WeatherConditionOverride;
import com.daypulse.ui.Chip;
import com.daypulse.ui.controls.IconButton;
import com.daypulse.ui.controls.ModernComboBox;
import com.daypulse.ui.controls.ModernSlider;
import com.daypulse.ui.controls.SvgIcons;
import com.daypulse.ui.controls.ToggleSwitch;
import javafx.collections.FXCollections;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

/**
 * Floating Dev/Demo override panel toggled with {@code Ctrl+Shift+D}.
 * Allows demonstrating weather conditions, AQI haze, time-of-day, and offline caching.
 */
public class DevDemoPanel extends VBox {

    private final AppContext context;
    private final ComboBox<WeatherConditionOverride> weatherCombo = new ModernComboBox<>();
    private final ComboBox<AqiOverride> aqiCombo = new ModernComboBox<>();
    private final ComboBox<TimeOfDayOverride> timeCombo = new ModernComboBox<>();
    private final ToggleSwitch offlineCheck = new ToggleSwitch("Simulate Offline (forces cache fallback)");
    private final Runnable onTogglePerfHud;
    private final Runnable onStartAutopilot;
    private final Runnable onOpenControlsGallery;

    private boolean updatingFromModel = false;
    private boolean open = false;

    public DevDemoPanel(AppContext context, Runnable onTogglePerfHud, Runnable onStartAutopilot) {
        this(context, onTogglePerfHud, onStartAutopilot, null);
    }

    public DevDemoPanel(
            AppContext context,
            Runnable onTogglePerfHud,
            Runnable onStartAutopilot,
            Runnable onOpenControlsGallery) {
        super(10);
        this.context = context;
        this.onTogglePerfHud = onTogglePerfHud;
        this.onStartAutopilot = onStartAutopilot;
        this.onOpenControlsGallery = onOpenControlsGallery;

        getStyleClass().add("dev-panel");
        setMaxWidth(350);
        setMaxHeight(USE_PREF_SIZE);
        setVisible(false);
        setManaged(false);
        setPadding(new Insets(16));

        buildUi();
        syncFromContext();
    }

    public boolean isOpen() {
        return open;
    }

    public void toggle() {
        if (open) {
            close();
        } else {
            open();
        }
    }

    public void open() {
        syncFromContext();
        open = true;
        setVisible(true);
        setManaged(true);
    }

    public void close() {
        open = false;
        setVisible(false);
        setManaged(false);
    }

    private void buildUi() {
        HBox header = new HBox(10);
        header.setAlignment(Pos.CENTER_LEFT);
        Chip badge = new Chip("Dev / Demo", "chip-violet", null);
        badge.setMinWidth(USE_PREF_SIZE);
        Label shortcut = new Label("Ctrl+Shift+D");
        shortcut.setMinWidth(USE_PREF_SIZE);
        shortcut.getStyleClass().addAll("type-12", "text-muted");
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        IconButton closeBtn = new IconButton(SvgIcons.Icon.CLOSE, "Close Dev Demo Panel", "Close (Ctrl+Shift+D)");
        closeBtn.setOnAction(e -> close());
        header.getChildren().addAll(badge, shortcut, spacer, closeBtn);

        weatherCombo.setMaxWidth(Double.MAX_VALUE);
        weatherCombo.getStyleClass().add("dp-combo");
        weatherCombo.setItems(FXCollections.observableArrayList(WeatherConditionOverride.values()));
        weatherCombo.setOnAction(e -> pushOverrides());

        aqiCombo.setMaxWidth(Double.MAX_VALUE);
        aqiCombo.getStyleClass().add("dp-combo");
        aqiCombo.setItems(FXCollections.observableArrayList(AqiOverride.values()));
        aqiCombo.setOnAction(e -> pushOverrides());

        timeCombo.setMaxWidth(Double.MAX_VALUE);
        timeCombo.getStyleClass().add("dp-combo");
        timeCombo.setItems(FXCollections.observableArrayList(TimeOfDayOverride.values()));
        timeCombo.setOnAction(e -> pushOverrides());

        offlineCheck.setAccentTone(ModernSlider.AccentTone.CORAL);
        offlineCheck.setOnAction(e -> pushOverrides());

        Button resetBtn = new Button("Reset to Live Conditions");
        resetBtn.getStyleClass().add("dp-secondary-btn");
        resetBtn.setMaxWidth(Double.MAX_VALUE);
        resetBtn.setOnAction(e -> {
            context.updateDemoOverrides(DemoOverrides.none());
            syncFromContext();
        });

        Button perfHudBtn = new Button("Perf HUD (Ctrl+Shift+F)");
        perfHudBtn.getStyleClass().addAll("dp-secondary-btn", "type-12");
        perfHudBtn.setMaxWidth(Double.MAX_VALUE);
        perfHudBtn.setOnAction(e -> {
            if (onTogglePerfHud != null) {
                onTogglePerfHud.run();
            }
        });

        Button autopilotBtn = new Button("Run 60s Autopilot Benchmark");
        autopilotBtn.getStyleClass().addAll("dp-primary-btn", "type-12");
        autopilotBtn.setMaxWidth(Double.MAX_VALUE);
        autopilotBtn.setOnAction(e -> {
            if (onStartAutopilot != null) {
                onStartAutopilot.run();
            }
        });

        Button galleryBtn = new Button("Control Kit Gallery (Ctrl+Shift+G)");
        galleryBtn.getStyleClass().addAll("dp-secondary-btn", "type-12");
        galleryBtn.setMaxWidth(Double.MAX_VALUE);
        galleryBtn.setOnAction(e -> {
            if (onOpenControlsGallery != null) {
                onOpenControlsGallery.run();
            }
        });

        getChildren().addAll(
                header,
                labeled("Weather Condition", weatherCombo),
                labeled("Air Quality (US AQI)", aqiCombo),
                labeled("Time of Day", timeCombo),
                offlineCheck,
                resetBtn,
                perfHudBtn,
                autopilotBtn,
                galleryBtn
        );
    }

    private void syncFromContext() {
        updatingFromModel = true;
        try {
            DemoOverrides current = context.getDemoOverrides();
            weatherCombo.setValue(current.weatherCondition());
            aqiCombo.setValue(current.aqiOverride());
            timeCombo.setValue(current.timeOfDay());
            offlineCheck.setSelected(current.simulateOffline());
        } finally {
            updatingFromModel = false;
        }
    }

    private void pushOverrides() {
        if (updatingFromModel) {
            return;
        }
        DemoOverrides updated = new DemoOverrides(
                weatherCombo.getValue() != null ? weatherCombo.getValue() : WeatherConditionOverride.LIVE,
                aqiCombo.getValue() != null ? aqiCombo.getValue() : AqiOverride.LIVE,
                timeCombo.getValue() != null ? timeCombo.getValue() : TimeOfDayOverride.LIVE,
                offlineCheck.isSelected());
        context.updateDemoOverrides(updated);
    }

    private static VBox labeled(String title, javafx.scene.Node control) {
        Label label = new Label(title);
        label.getStyleClass().addAll("type-12", "text-muted");
        return new VBox(4, label, control);
    }
}
