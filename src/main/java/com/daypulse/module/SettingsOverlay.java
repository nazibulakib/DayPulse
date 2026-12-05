package com.daypulse.module;

import com.daypulse.app.AppContext;
import com.daypulse.core.CityLocation;
import com.daypulse.core.Settings;
import com.daypulse.core.TemperatureUnit;
import com.daypulse.core.ThemePreference;
import com.daypulse.core.TimeFormat;
import com.daypulse.data.SecretsStore;
import com.daypulse.ui.Icons;
import com.daypulse.ui.MotionTokens;
import com.daypulse.util.VaultException;
import javafx.animation.FadeTransition;
import javafx.collections.FXCollections;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Slider;
import javafx.scene.control.TextField;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.stage.DirectoryChooser;
import javafx.util.Duration;

import java.io.File;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * Preferences modal covering profile, city, units, time/bedtime, caffeine half-life,
 * theme, text scale (90-130%), Reduce Motion, alert sounds, music folders, optional Jamendo key,
 * cache clearing, and Data Sources attribution.
 */
public class SettingsOverlay extends StackPane {

    private final AppContext context;
    private final Consumer<String> toastNotifier;

    private final TextField nameField = new TextField();
    private final ComboBox<CityLocation> cityCombo = new ComboBox<>();
    private final ComboBox<TemperatureUnit> unitCombo = new ComboBox<>();
    private final ComboBox<TimeFormat> timeFormatCombo = new ComboBox<>();
    private final ComboBox<ThemePreference> themeCombo = new ComboBox<>();
    private final ComboBox<LocalTime> bedtimeCombo = new ComboBox<>();
    private final Slider halfLifeSlider = new Slider(3.0, 8.0, 5.0);
    private final Label halfLifeValue = new Label("5.0 h");
    private final Slider textScaleSlider = new Slider(90, 130, 100);
    private final Label textScaleValue = new Label("100%");
    private final CheckBox reduceMotionCheck = new CheckBox("Reduce Motion (disables sky particles & parallax)");
    private final CheckBox alertSoundCheck = new CheckBox("Play soft chime for timer and kitchen alerts");
    private final Label foldersLabel = new Label("No music folders added");
    private final PasswordField jamendoKeyField = new PasswordField();

    private final List<String> pendingMusicFolders = new ArrayList<>();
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
        VBox modal = new VBox(14);
        modal.setMaxWidth(620);
        modal.setMaxHeight(680);
        modal.getStyleClass().add("modal-card");

        HBox header = new HBox(12);
        header.setAlignment(Pos.CENTER_LEFT);
        Label title = new Label("Settings");
        title.getStyleClass().addAll("font-serif", "type-28");
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        Button closeBtn = new Button();
        closeBtn.setGraphic(Icons.closeIcon());
        closeBtn.getStyleClass().add("icon-btn");
        closeBtn.setAccessibleText("Close Settings");
        closeBtn.setOnAction(e -> close());
        header.getChildren().addAll(title, spacer, closeBtn);

        VBox form = new VBox(14);
        form.setPadding(new Insets(4, 8, 8, 2));

        nameField.getStyleClass().add("dp-field");
        nameField.setPromptText("Your name");

        cityCombo.setMaxWidth(Double.MAX_VALUE);
        cityCombo.getStyleClass().add("dp-combo");
        cityCombo.setItems(FXCollections.observableArrayList(CityLocation.PRESETS));

        unitCombo.setMaxWidth(Double.MAX_VALUE);
        unitCombo.getStyleClass().add("dp-combo");
        unitCombo.setItems(FXCollections.observableArrayList(TemperatureUnit.values()));

        timeFormatCombo.setMaxWidth(Double.MAX_VALUE);
        timeFormatCombo.getStyleClass().add("dp-combo");
        timeFormatCombo.setItems(FXCollections.observableArrayList(TimeFormat.values()));

        themeCombo.setMaxWidth(Double.MAX_VALUE);
        themeCombo.getStyleClass().add("dp-combo");
        themeCombo.setItems(FXCollections.observableArrayList(ThemePreference.values()));

        bedtimeCombo.setMaxWidth(Double.MAX_VALUE);
        bedtimeCombo.getStyleClass().add("dp-combo");
        bedtimeCombo.setItems(FXCollections.observableArrayList(buildBedtimeOptions()));

        halfLifeSlider.setBlockIncrement(0.5);
        halfLifeSlider.valueProperty().addListener((o, ov, nv) ->
                halfLifeValue.setText(String.format("%.1f h", Math.round(nv.doubleValue() * 2.0) / 2.0)));
        HBox halfLifeRow = new HBox(12, halfLifeSlider, halfLifeValue);
        HBox.setHgrow(halfLifeSlider, Priority.ALWAYS);
        halfLifeRow.setAlignment(Pos.CENTER_LEFT);

        textScaleSlider.setBlockIncrement(5);
        textScaleSlider.valueProperty().addListener((o, ov, nv) ->
                textScaleValue.setText((Math.round(nv.doubleValue() / 5.0) * 5) + "%"));
        HBox scaleRow = new HBox(12, textScaleSlider, textScaleValue);
        HBox.setHgrow(textScaleSlider, Priority.ALWAYS);
        scaleRow.setAlignment(Pos.CENTER_LEFT);

        reduceMotionCheck.getStyleClass().add("dp-check");
        alertSoundCheck.getStyleClass().add("dp-check");

        Button addFolderBtn = new Button("Add Music Folder");
        addFolderBtn.getStyleClass().add("dp-secondary-btn");
        addFolderBtn.setOnAction(e -> pickMusicFolder());
        Button clearFoldersBtn = new Button("Clear");
        clearFoldersBtn.getStyleClass().add("dp-secondary-btn");
        clearFoldersBtn.setOnAction(e -> {
            pendingMusicFolders.clear();
            updateFoldersLabel();
        });
        foldersLabel.getStyleClass().addAll("type-12", "text-muted");
        foldersLabel.setWrapText(true);
        HBox folderActions = new HBox(8, addFolderBtn, clearFoldersBtn);

        jamendoKeyField.getStyleClass().add("dp-field");
        jamendoKeyField.setPromptText("Optional Jamendo Client ID (saved locally in ~/.daypulse/secrets.json)");

        Button clearCacheBtn = new Button("Clear Cached Data");
        clearCacheBtn.getStyleClass().add("dp-secondary-btn");
        clearCacheBtn.setOnAction(e -> {
            int cleared = context.clearAllCaches();
            toastNotifier.accept("Cleared " + cleared + " cached file(s)");
        });

        VBox aboutBox = new VBox(4);
        aboutBox.getStyleClass().add("glass-card-subtle");
        Label aboutTitle = new Label("About & Data Sources");
        aboutTitle.getStyleClass().add("type-14");
        Label aboutBody = new Label(
                "DayPulse stores all preferences, playlists, favorites, logs, and caches locally in ~/.daypulse/. "
                        + "Active sources: Open-Meteo.com (CC BY 4.0), Radio Browser, Jamendo API v3.0 (CC), "
                        + "TheMealDB (API v1), schema.org Recipe pages, and Open Food Facts (ODbL). "
                        + "Upcoming sources: Wikipedia and RSS feeds.");
        aboutBody.getStyleClass().addAll("type-12", "text-muted");
        aboutBody.setWrapText(true);
        aboutBox.getChildren().addAll(aboutTitle, aboutBody);

        form.getChildren().addAll(
                labeled("Name", nameField),
                twoColumn(labeled("Home City", cityCombo), labeled("Theme", themeCombo)),
                twoColumn(labeled("Units", unitCombo), labeled("Clock Format", timeFormatCombo)),
                twoColumn(labeled("Target Bedtime", bedtimeCombo), labeled("Caffeine Half-life (3-8 h)", halfLifeRow)),
                labeled("Text Size (90-130%)", scaleRow),
                reduceMotionCheck,
                alertSoundCheck,
                divider(),
                labeled("Local Music Folders", new VBox(6, folderActions, foldersLabel)),
                labeled("Optional Jamendo Client ID", jamendoKeyField),
                clearCacheBtn,
                aboutBox
        );

        ScrollPane scroller = new ScrollPane(form);
        scroller.setFitToWidth(true);
        VBox.setVgrow(scroller, Priority.ALWAYS);

        Region bottomSpacer = new Region();
        HBox.setHgrow(bottomSpacer, Priority.ALWAYS);
        Button cancelBtn = new Button("Cancel");
        cancelBtn.getStyleClass().add("dp-secondary-btn");
        cancelBtn.setOnAction(e -> close());
        Button saveBtn = new Button("Save Preferences");
        saveBtn.getStyleClass().add("dp-primary-btn");
        saveBtn.setOnAction(e -> saveAndClose());
        HBox footer = new HBox(10, bottomSpacer, cancelBtn, saveBtn);
        footer.setAlignment(Pos.CENTER_RIGHT);

        modal.getChildren().addAll(header, scroller, footer);
        return modal;
    }

    private void loadCurrentValues() {
        Settings s = context.getSettings();
        nameField.setText(s.userName());
        cityCombo.setValue(s.city());
        unitCombo.setValue(s.temperatureUnit());
        timeFormatCombo.setValue(s.timeFormat());
        themeCombo.setValue(s.themePreference());
        bedtimeCombo.setValue(s.bedtime());
        halfLifeSlider.setValue(s.caffeineHalfLifeHours());
        halfLifeValue.setText(String.format("%.1f h", s.caffeineHalfLifeHours()));
        textScaleSlider.setValue(s.textScalePercent());
        textScaleValue.setText(s.textScalePercent() + "%");
        reduceMotionCheck.setSelected(s.reduceMotion());
        alertSoundCheck.setSelected(s.alertSoundEnabled());
        pendingMusicFolders.clear();
        pendingMusicFolders.addAll(s.musicFolders());
        updateFoldersLabel();

        SecretsStore.SecretsData secrets = context.getSecretsStore().load();
        jamendoKeyField.setText(secrets.jamendoClientId());
    }

    private void saveAndClose() {
        Settings prev = context.getSettings();
        double halfLife = Math.round(halfLifeSlider.getValue() * 2.0) / 2.0;
        int textScale = (int) (Math.round(textScaleSlider.getValue() / 5.0) * 5);

        Settings updated = new Settings(
                nameField.getText(),
                cityCombo.getValue() != null ? cityCombo.getValue() : prev.city(),
                unitCombo.getValue() != null ? unitCombo.getValue() : prev.temperatureUnit(),
                timeFormatCombo.getValue() != null ? timeFormatCombo.getValue() : prev.timeFormat(),
                themeCombo.getValue() != null ? themeCombo.getValue() : prev.themePreference(),
                bedtimeCombo.getValue() != null ? bedtimeCombo.getValue() : prev.bedtime(),
                halfLife,
                textScale,
                reduceMotionCheck.isSelected(),
                alertSoundCheck.isSelected(),
                List.copyOf(pendingMusicFolders),
                true);
        try {
            SecretsStore.SecretsData existing = context.getSecretsStore().load();
            context.getSecretsStore().save(new SecretsStore.SecretsData(
                    jamendoKeyField.getText(),
                    existing.youtubeApiKey()));
        } catch (VaultException ex) {
            context.updateSettings(updated);
            toastNotifier.accept("Settings saved, but could not store key: " + ex.getMessage());
            close();
            return;
        }
        context.updateSettings(updated);
        toastNotifier.accept("Preferences saved");
        close();
    }

    private void pickMusicFolder() {
        if (getScene() == null || getScene().getWindow() == null) {
            return;
        }
        DirectoryChooser chooser = new DirectoryChooser();
        chooser.setTitle("Choose Music Folder");
        File chosen = chooser.showDialog(getScene().getWindow());
        if (chosen != null) {
            String path = chosen.getAbsolutePath();
            if (!pendingMusicFolders.contains(path)) {
                pendingMusicFolders.add(path);
                updateFoldersLabel();
            }
        }
    }

    private void updateFoldersLabel() {
        if (pendingMusicFolders.isEmpty()) {
            foldersLabel.setText("No music folders added yet (used in SoundPulse).");
        } else {
            foldersLabel.setText(String.join(", ", pendingMusicFolders));
        }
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
