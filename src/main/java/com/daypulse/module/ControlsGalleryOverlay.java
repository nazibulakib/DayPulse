package com.daypulse.module;

import com.daypulse.app.AppContext;
import com.daypulse.core.DayPulseEvent;
import com.daypulse.core.ThemePreference;
import com.daypulse.ui.Motion;
import com.daypulse.ui.controls.AnimatedTabs;
import com.daypulse.ui.controls.IconButton;
import com.daypulse.ui.controls.InAppDialog;
import com.daypulse.ui.controls.ModernComboBox;
import com.daypulse.ui.controls.ModernSlider;
import com.daypulse.ui.controls.ModernTooltip;
import com.daypulse.ui.controls.ProgressRing;
import com.daypulse.ui.controls.RangeSlider;
import com.daypulse.ui.controls.SegmentedControl;
import com.daypulse.ui.controls.SmoothScroll;
import com.daypulse.ui.controls.Stepper;
import com.daypulse.ui.controls.SvgIcons;
import com.daypulse.ui.controls.ToastStack;
import com.daypulse.ui.controls.ToggleSwitch;
import javafx.application.Platform;
import javafx.collections.FXCollections;
import javafx.geometry.Insets;
import javafx.geometry.NodeOrientation;
import javafx.geometry.Orientation;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ListView;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TextField;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;

import java.util.List;

/**
 * Dev-only interactive Controls Gallery displaying every Step B UI primitive across normal,
 * active, vertical, RTL, and disabled states in both Dark and Light themes.
 */
public class ControlsGalleryOverlay extends StackPane {

    private final AppContext context;
    private final StackPane scrim = new StackPane();
    private final VBox card = new VBox(14);
    private final VBox galleryBody = new VBox(16);
    private final StackPane dialogLayerHost = new StackPane();
    private final ToastStack galleryToasts = new ToastStack(4);

    private SegmentedControl<ThemePreference> themeSwitcher;
    private ToggleSwitch reduceMotionToggle;
    private ToggleSwitch rtlToggle;

    public ControlsGalleryOverlay(AppContext context) {
        this.context = context;
        setVisible(false);
        setManaged(false);
        setAlignment(Pos.CENTER);

        scrim.getStyleClass().add("dp-dialog-scrim");
        scrim.setOnMouseClicked(e -> {
            if (e.getTarget() == scrim) {
                close();
            }
        });

        card.getStyleClass().add("modal-card");
        card.setMaxWidth(1040);
        card.setPrefWidth(980);
        card.setMaxHeight(680);
        card.setPrefHeight(640);
        card.setPadding(new Insets(20, 22, 18, 22));
        card.setOnMouseClicked(e -> e.consume());

        card.getChildren().addAll(buildHeader(), buildScrollBody());

        StackPane.setAlignment(galleryToasts, Pos.BOTTOM_RIGHT);
        dialogLayerHost.setPickOnBounds(false);

        getChildren().addAll(scrim, card, galleryToasts, dialogLayerHost);

        addEventFilter(KeyEvent.KEY_PRESSED, event -> {
            if (event.getCode() == KeyCode.ESCAPE && isVisible()) {
                close();
                event.consume();
            }
        });
        if (context != null) {
            context.getEventBus().subscribe(DayPulseEvent.SettingsChanged.class,
                    e -> Platform.runLater(this::syncHeaderState));
        }
    }

    public void open() {
        syncHeaderState();
        setVisible(true);
        setManaged(true);
        card.requestFocus();
        Motion.pop(card);
    }

    public void close() {
        if (!isVisible()) {
            return;
        }
        setVisible(false);
        setManaged(false);
    }

    public void toggle() {
        if (isVisible()) {
            close();
        } else {
            open();
        }
    }

    private HBox buildHeader() {
        VBox titleBox = new VBox(2);
        Label title = new Label("Control Kit Gallery (Dev)");
        title.getStyleClass().addAll("type-16", "type-bold", "dp-text");
        Label sub = new Label("Phase 11 Step B reusable primitives — Dark/Light, RTL, keyboard & motion states");
        sub.getStyleClass().addAll("type-12", "text-muted");
        titleBox.getChildren().addAll(title, sub);
        HBox.setHgrow(titleBox, Priority.ALWAYS);

        themeSwitcher = new SegmentedControl<>(List.of(
                new SegmentedControl.Segment<>(ThemePreference.DARK, "Dark", SvgIcons.Icon.MOON),
                new SegmentedControl.Segment<>(ThemePreference.LIGHT, "Light", SvgIcons.Icon.SUN)
        ));
        themeSwitcher.setAccentTone(ModernSlider.AccentTone.BLUE);
        themeSwitcher.setMinWidth(Region.USE_PREF_SIZE);
        themeSwitcher.selectedValueProperty().addListener((obs, ov, nv) -> {
            if (nv != null && context != null && context.getSettings().themePreference() != nv) {
                context.updateSettings(context.getSettings().withThemePreference(nv));
            }
        });

        reduceMotionToggle = new ToggleSwitch("Reduce Motion");
        reduceMotionToggle.setAccentTone(ModernSlider.AccentTone.VIOLET);
        reduceMotionToggle.setMinWidth(Region.USE_PREF_SIZE);
        reduceMotionToggle.selectedProperty().addListener((obs, ov, nv) -> {
            Motion.setReduceMotion(nv);
            if (context != null && context.getSettings().reduceMotion() != nv) {
                context.updateSettings(context.getSettings().withReduceMotion(nv));
            }
        });

        rtlToggle = new ToggleSwitch("RTL");
        rtlToggle.setAccentTone(ModernSlider.AccentTone.MINT);
        rtlToggle.setMinWidth(Region.USE_PREF_SIZE);
        rtlToggle.selectedProperty().addListener((obs, ov, nv) ->
                galleryBody.setNodeOrientation(nv ? NodeOrientation.RIGHT_TO_LEFT : NodeOrientation.LEFT_TO_RIGHT));

        IconButton closeBtn = new IconButton(SvgIcons.Icon.CLOSE, "Close gallery", "Close (Esc)");
        closeBtn.setMinWidth(Region.USE_PREF_SIZE);
        closeBtn.setOnAction(e -> close());

        HBox header = new HBox(12, titleBox, themeSwitcher, reduceMotionToggle, rtlToggle, closeBtn);
        header.setAlignment(Pos.CENTER_LEFT);
        return header;
    }

    private ScrollPane buildScrollBody() {
        galleryBody.setPadding(new Insets(4, 10, 12, 2));
        galleryBody.getChildren().addAll(
                buildSlidersSection(),
                buildSwitchesAndNavigationSection(),
                buildButtonsAndInputsSection(),
                buildFeedbackAndScrollSection()
        );

        ScrollPane scroll = new ScrollPane(galleryBody);
        scroll.setFitToWidth(true);
        scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        scroll.setStyle("-fx-background-color: transparent; -fx-background: transparent;");
        SmoothScroll.attach(scroll);
        VBox.setVgrow(scroll, Priority.ALWAYS);
        return scroll;
    }

    private VBox buildSlidersSection() {
        ModernSlider volumeSlider = new ModernSlider(0, 100, 72);
        volumeSlider.setAccentTone(ModernSlider.AccentTone.AMBER);
        volumeSlider.setMajorTickUnit(25);
        volumeSlider.setShowTickMarks(true);
        volumeSlider.setShowTickLabels(true);
        volumeSlider.setValueSuffix("%");

        ModernSlider snapSlider = new ModernSlider(0, 10, 6);
        snapSlider.setAccentTone(ModernSlider.AccentTone.BLUE);
        snapSlider.setMajorTickUnit(2);
        snapSlider.setMinorTickCount(0);
        snapSlider.setSnapToTicks(true);
        snapSlider.setShowTickMarks(true);
        snapSlider.setShowTickLabels(true);

        ModernSlider disabledSlider = new ModernSlider(0, 100, 40);
        disabledSlider.setAccentTone(ModernSlider.AccentTone.MINT);
        disabledSlider.setDisable(true);

        Button tweenBtn = new Button("Spring Tween to 20% / 85%");
        tweenBtn.getStyleClass().addAll("dp-secondary-btn", "type-12");
        tweenBtn.setOnAction(e -> volumeSlider.animateTo(volumeSlider.getValue() > 50 ? 20 : 85));

        VBox leftSliders = new VBox(12,
                labeled("ModernSlider (Amber + ticks + bubble)", volumeSlider),
                tweenBtn,
                labeled("Snap Ticks (Blue, step=2)", snapSlider),
                labeled("Disabled Slider", disabledSlider));
        HBox.setHgrow(leftSliders, Priority.ALWAYS);

        HBox eqBank = new HBox(14);
        eqBank.setAlignment(Pos.CENTER);
        double[] bands = {4.5, -2.0, 6.0, 1.5, -4.0};
        String[] labels = {"60Hz", "230Hz", "910Hz", "4kHz", "14kHz"};
        ModernSlider.AccentTone[] tones = {
                ModernSlider.AccentTone.ROSE,
                ModernSlider.AccentTone.CORAL,
                ModernSlider.AccentTone.AMBER,
                ModernSlider.AccentTone.MINT,
                ModernSlider.AccentTone.VIOLET
        };
        for (int i = 0; i < bands.length; i++) {
            ModernSlider eq = new ModernSlider(-12, 12, bands[i]);
            eq.setOrientation(Orientation.VERTICAL);
            eq.setEqCenterZero(true);
            eq.setMajorTickUnit(6);
            eq.setShowTickMarks(true);
            eq.setShowTickLabels(i == 0);
            eq.setValueSuffix(" dB");
            eq.setAccentTone(tones[i]);
            eq.setPrefHeight(160);
            Label bandLbl = new Label(labels[i]);
            bandLbl.getStyleClass().addAll("type-11", "text-muted");
            VBox col = new VBox(6, eq, bandLbl);
            col.setAlignment(Pos.CENTER);
            eqBank.getChildren().add(col);
        }

        RangeSlider tempRange = new RangeSlider(5, 40, 18, 26);
        tempRange.setAccentTone(ModernSlider.AccentTone.CORAL);
        tempRange.setMinGap(2);
        tempRange.setSnapStep(1);
        tempRange.setUnitSuffix(" °C");

        RangeSlider disabledRange = new RangeSlider(0, 100, 25, 70);
        disabledRange.setAccentTone(ModernSlider.AccentTone.VIOLET);
        disabledRange.setDisable(true);

        VBox rightSliders = new VBox(12,
                labeled("Vertical EQ Sliders (dB center-zero line)", eqBank),
                labeled("RangeSlider (Comfortable temp dual-thumb)", tempRange),
                labeled("Disabled RangeSlider", disabledRange));
        rightSliders.setPrefWidth(420);

        HBox row = new HBox(18, leftSliders, rightSliders);
        return sectionCard("Sliders & Range Controls", row);
    }

    private VBox buildSwitchesAndNavigationSection() {
        ToggleSwitch tsAmber = new ToggleSwitch("Auto crossfade theme");
        tsAmber.setSelected(true);
        tsAmber.setAccentTone(ModernSlider.AccentTone.AMBER);

        ToggleSwitch tsRose = new ToggleSwitch("Duck music for alerts");
        tsRose.setSelected(true);
        tsRose.setAccentTone(ModernSlider.AccentTone.ROSE);

        ToggleSwitch tsBlue = new ToggleSwitch("Prefer HTTPS streams");
        tsBlue.setSelected(false);
        tsBlue.setAccentTone(ModernSlider.AccentTone.BLUE);

        ToggleSwitch tsDisabled = new ToggleSwitch("Disabled switch (locked ON)");
        tsDisabled.setSelected(true);
        tsDisabled.setDisable(true);

        VBox togglesCol = new VBox(10, tsAmber, tsRose, tsBlue, tsDisabled);
        togglesCol.setPrefWidth(260);

        SegmentedControl<String> focusSeg = new SegmentedControl<>(List.of(
                new SegmentedControl.Segment<>("25", "25 min"),
                new SegmentedControl.Segment<>("50", "50 min"),
                new SegmentedControl.Segment<>("custom", "Custom", SvgIcons.Icon.CLOCK)
        ));
        focusSeg.setAccentTone(ModernSlider.AccentTone.MINT);

        SegmentedControl<String> vizSeg = new SegmentedControl<>(List.of(
                new SegmentedControl.Segment<>("bars", "Bars"),
                new SegmentedControl.Segment<>("ring", "Circular"),
                new SegmentedControl.Segment<>("wave", "Wave")
        ));
        vizSeg.setAccentTone(ModernSlider.AccentTone.ROSE);
        vizSeg.selectIndex(1);

        Stepper servingsStepper = new Stepper(1, 24, 4, 1);
        servingsStepper.setDisplayMinWidth(104);
        servingsStepper.setValueFormatter(v -> v + (v == 1 ? " serving" : " servings"));

        Stepper disabledStepper = new Stepper(1, 10, 3, 1);
        disabledStepper.setDisable(true);

        HBox steppersRow = new HBox(12, servingsStepper, disabledStepper);
        steppersRow.setAlignment(Pos.CENTER_LEFT);

        VBox segAndStepperCol = new VBox(12,
                labeled("SegmentedControl (Focus duration)", focusSeg),
                labeled("SegmentedControl (Visualizer style)", vizSeg),
                labeled("Stepper (Rolling digits + disabled)", steppersRow));
        HBox.setHgrow(segAndStepperCol, Priority.ALWAYS);

        AnimatedTabs demoTabs = new AnimatedTabs();
        demoTabs.setAccentTone(ModernSlider.AccentTone.BLUE);
        demoTabs.setTabs(List.of(
                new AnimatedTabs.TabSpec("morning", "Morning", SvgIcons.Icon.SUN,
                        () -> tabSampleCard("Sky, AQI & circadian schedule controls ready.")),
                new AnimatedTabs.TabSpec("radio", "Radio", SvgIcons.Icon.RADIO,
                        () -> tabSampleCard("Live stations, presets & equalizer bands ready.")),
                new AnimatedTabs.TabSpec("cook", "Kitchen", SvgIcons.Icon.COFFEE,
                        () -> tabSampleCard("Servings stepper & timers ready.")),
                new AnimatedTabs.TabSpec("locked", "Locked", SvgIcons.Icon.SETTINGS,
                        () -> tabSampleCard("Disabled tab content"))
        ));
        demoTabs.setTabDisable(3, true);

        HBox topRow = new HBox(18, togglesCol, segAndStepperCol);
        return sectionCard("Switches, Segments, Steppers & AnimatedTabs", new VBox(14, topRow, demoTabs));
    }

    private VBox buildButtonsAndInputsSection() {
        IconButton playBtn = new IconButton(SvgIcons.Icon.PLAY, "Play stream", "Play (Space)");
        IconButton favBtn = new IconButton(SvgIcons.Icon.HEART_FILLED, "Favorite station", "Favorited");
        favBtn.setActiveToggled(true);
        IconButton eqBtn = new IconButton(SvgIcons.Icon.SLIDERS, "Equalizer", "Open Equalizer");
        IconButton disabledBtn = new IconButton(SvgIcons.Icon.WIFI_OFF, "Disabled", "Offline");
        disabledBtn.setDisable(true);

        HBox iconBtns = new HBox(10, playBtn, favBtn, eqBtn, disabledBtn);
        iconBtns.setAlignment(Pos.CENTER_LEFT);

        ModernComboBox<String> stationCombo = new ModernComboBox<>(
                FXCollections.observableArrayList(
                        "Dhaka FM 90.4", "Radio Foorti", "Lofi Girl Chill", "Classical KUSC", "BBC World Service"
                ));
        stationCombo.getSelectionModel().selectFirst();
        stationCombo.setMaxWidth(240);

        TextField searchField = new TextField();
        searchField.setPromptText("Focus ring text field...");
        searchField.getStyleClass().addAll("dp-field", "type-13");
        searchField.setPrefWidth(220);

        HBox inputsRow = new HBox(12, stationCombo, searchField);
        inputsRow.setAlignment(Pos.CENTER_LEFT);

        FlowPane svgGrid = new FlowPane(8, 8);
        SvgIcons.Icon[] sampleIcons = {
                SvgIcons.Icon.SUN, SvgIcons.Icon.MOON, SvgIcons.Icon.BOOK_OPEN, SvgIcons.Icon.FLAME,
                SvgIcons.Icon.COFFEE, SvgIcons.Icon.RADIO, SvgIcons.Icon.SPARKLES, SvgIcons.Icon.PLAY,
                SvgIcons.Icon.HEART, SvgIcons.Icon.VOLUME, SvgIcons.Icon.SETTINGS, SvgIcons.Icon.SLIDERS,
                SvgIcons.Icon.SEARCH, SvgIcons.Icon.DOWNLOAD, SvgIcons.Icon.CLOCK, SvgIcons.Icon.ACTIVITY
        };
        for (SvgIcons.Icon icon : sampleIcons) {
            StackPane badge = new StackPane(SvgIcons.sized(icon, 16));
            badge.setMinSize(32, 32);
            badge.setPrefSize(32, 32);
            badge.setStyle("-fx-background-color: -dp-glass-bottom; -fx-background-radius: 9px; "
                    + "-fx-border-color: -dp-border; -fx-border-radius: 9px;");
            ModernTooltip.install(badge, icon.name());
            svgGrid.getChildren().add(badge);
        }

        VBox left = new VBox(12,
                labeled("IconButtons (Click for ripple + hover tooltip)", iconBtns),
                labeled("ModernComboBox & Input Focus Glow", inputsRow));
        HBox.setHgrow(left, Priority.ALWAYS);

        VBox right = new VBox(8, labeled("Lucide Vector Icon Set (ISC License)", svgGrid));
        right.setPrefWidth(360);

        return sectionCard("Buttons, Inputs & Vector Icon Set", new HBox(18, left, right));
    }

    private VBox buildFeedbackAndScrollSection() {
        ProgressRing detRing = new ProgressRing(46);
        detRing.setAccentTone(ModernSlider.AccentTone.MINT);
        detRing.setShowPercentLabel(true);
        detRing.setProgress(0.68);

        ProgressRing indRing = new ProgressRing(38);
        indRing.setAccentTone(ModernSlider.AccentTone.ROSE);
        indRing.setProgress(-1);

        ModernSlider ringScrub = new ModernSlider(0, 100, 68);
        ringScrub.setAccentTone(ModernSlider.AccentTone.MINT);
        ringScrub.setPrefWidth(180);
        ringScrub.valueProperty().addListener((o, a, b) -> detRing.setProgress(b.doubleValue() / 100.0));

        HBox ringsRow = new HBox(14, detRing, indRing, ringScrub);
        ringsRow.setAlignment(Pos.CENTER_LEFT);

        Button infoDlgBtn = new Button("In-App Info Dialog");
        infoDlgBtn.getStyleClass().addAll("dp-secondary-btn", "type-12");
        infoDlgBtn.setOnAction(e -> InAppDialog.info(
                dialogLayerHost,
                "In-App Overlay Dialog",
                "Replaces OS alerts with a theme-aware frosted card, backdrop scrim, and Escape dismissal.",
                ModernSlider.AccentTone.BLUE));

        Button confirmDlgBtn = new Button("Confirm Dialog");
        confirmDlgBtn.getStyleClass().addAll("dp-primary-btn", "type-12");
        confirmDlgBtn.setOnAction(e -> InAppDialog.confirm(
                dialogLayerHost,
                "Reset Gallery Values?",
                "Demonstration of primary confirmation action with focus ring and Reduce Motion support.",
                "Reset Now",
                "Cancel",
                ModernSlider.AccentTone.CORAL,
                () -> galleryToasts.show("Confirmed", "In-app dialog action triggered", ToastStack.Kind.SUCCESS)));

        Button toastSuccessBtn = new Button("Success Toast");
        toastSuccessBtn.getStyleClass().addAll("dp-secondary-btn", "type-12");
        toastSuccessBtn.setOnAction(e ->
                galleryToasts.show("Station Saved", "Added Dhaka FM 90.4 to quick-tune slot 1", ToastStack.Kind.SUCCESS));

        Button toastWarnBtn = new Button("Warning Toast");
        toastWarnBtn.getStyleClass().addAll("dp-secondary-btn", "type-12");
        toastWarnBtn.setOnAction(e ->
                galleryToasts.show("Stream Retrying", "Backoff reconnect attempt 2 of 5", ToastStack.Kind.WARNING));

        FlowPane triggers = new FlowPane(8, 8, infoDlgBtn, confirmDlgBtn, toastSuccessBtn, toastWarnBtn);

        VBox left = new VBox(12,
                labeled("ProgressRing (Determinate + Indeterminate)", ringsRow),
                labeled("InAppDialog & ToastStack Triggers", triggers));
        HBox.setHgrow(left, Priority.ALWAYS);

        ListView<String> smoothList = new ListView<>(FXCollections.observableArrayList(
                "01 · Dhaka FM 90.4 (128 kbps)",
                "02 · Radio Foorti (96 kbps)",
                "03 · Bangladesh Betar",
                "04 · ABC Radio 89.2",
                "05 · Lofi Girl Chill",
                "06 · SomaFM Groove Salad",
                "07 · KUSC Classical",
                "08 · Radio Paradise",
                "09 · Jazz24 Live",
                "10 · SomaFM Drone Zone",
                "11 · BBC World Service",
                "12 · FIP Paris",
                "13 · Shoma FM Ambient",
                "14 · Radio Swiss Classic",
                "15 · Nightride FM Synthwave"
        ));
        smoothList.setPrefHeight(138);
        smoothList.setPrefWidth(360);
        SmoothScroll.attachListView(smoothList);

        VBox right = new VBox(8, labeled("SmoothScroll Overlay Scrollbar List", smoothList));
        right.setPrefWidth(360);

        return sectionCard("Progress Rings, Dialogs, Toasts & Overlay Scroll", new HBox(18, left, right));
    }

    private void syncHeaderState() {
        if (context != null) {
            ThemePreference pref = context.getSettings().themePreference();
            if (pref == ThemePreference.LIGHT) {
                themeSwitcher.setSelectedValue(ThemePreference.LIGHT);
            } else {
                themeSwitcher.setSelectedValue(ThemePreference.DARK);
            }
            reduceMotionToggle.setSelected(Motion.isReduceMotion());
        }
    }

    private static VBox sectionCard(String heading, Node content) {
        Label headLbl = new Label(heading);
        headLbl.getStyleClass().addAll("type-13", "type-bold", "dp-text");
        VBox box = new VBox(10, headLbl, content);
        box.getStyleClass().add("glass-card");
        box.setPadding(new Insets(14, 16, 14, 16));
        return box;
    }

    private static VBox labeled(String caption, Node node) {
        Label lbl = new Label(caption);
        lbl.getStyleClass().addAll("type-11", "text-muted");
        return new VBox(5, lbl, node);
    }

    private static Region tabSampleCard(String message) {
        Label lbl = new Label(message);
        lbl.getStyleClass().addAll("type-12", "text-muted");
        HBox box = new HBox(lbl);
        box.setPadding(new Insets(10, 12, 10, 12));
        box.setStyle("-fx-background-color: -dp-glass-bottom; -fx-background-radius: 10px; "
                + "-fx-border-color: -dp-border; -fx-border-radius: 10px;");
        return box;
    }
}
