package com.daypulse.app;

import com.daypulse.core.DayPulseModule;
import com.daypulse.core.MotionSettings;
import com.daypulse.core.ThemeMode;
import com.daypulse.module.DigestOverlay;
import com.daypulse.ui.Chip;
import com.daypulse.ui.FloatingDock;
import com.daypulse.ui.Icons;
import com.daypulse.ui.MotionTokens;
import com.daypulse.ui.PlaceholderSkyPane;
import com.daypulse.ui.Toast;
import javafx.animation.ParallelTransition;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.Tooltip;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.function.Consumer;

/**
 * Coordinates the DayPulse Daily Rhythm Hub shell: ambient sky backdrop,
 * top header bar, single-workspace viewport with parallax transitions,
 * bottom floating dock, toast notifications, and the Digest slide-over.
 */
public class ShellController {

    private static final DateTimeFormatter HEADER_DATE_FORMAT = DateTimeFormatter.ofPattern("EEEE, MMM d");

    private final ModuleRegistry registry;
    private final MotionSettings motionSettings;
    private final Consumer<String> externalUrlOpener;
    private final Consumer<ThemeMode> themeApplier;

    private final StackPane root = new StackPane();
    private final PlaceholderSkyPane skyPane = new PlaceholderSkyPane();
    private final BorderPane mainChrome = new BorderPane();
    private final StackPane workspaceViewport = new StackPane();
    private final Toast toast = new Toast();

    private final FloatingDock dock;
    private final DigestOverlay digestOverlay;
    private Button themeToggleButton;
    private Button motionToggleButton;

    private ThemeMode themeMode = ThemeMode.DARK;
    private DayPulseModule activeModule;
    private int activeIndex = -1;
    private ParallelTransition activeTransition;

    public ShellController(
            ModuleRegistry registry,
            MotionSettings motionSettings,
            Consumer<String> externalUrlOpener,
            Consumer<ThemeMode> themeApplier) {
        this.registry = registry;
        this.motionSettings = motionSettings;
        this.externalUrlOpener = externalUrlOpener;
        this.themeApplier = themeApplier;

        this.dock = new FloatingDock(
                registry.getModules(),
                motionSettings::isReduceMotion,
                this::selectModule,
                this::toggleDigest);

        this.digestOverlay = new DigestOverlay(motionSettings, this.externalUrlOpener);
        this.digestOverlay.setOnCloseCallback(() -> dock.setDigestOpen(false));

        buildLayout();
        motionSettings.reduceMotionProperty().addListener((obs, o, reduced) -> {
            skyPane.setReduceMotion(reduced);
            updateMotionButtonText(reduced);
        });
    }

    public StackPane getRoot() {
        return root;
    }

    /**
     * Installs shell-wide keyboard shortcuts (`Ctrl+1..5`, `Ctrl+D`, `Esc`).
     */
    public void attachShortcuts(Scene scene) {
        scene.addEventFilter(KeyEvent.KEY_PRESSED, event -> {
            if (event.getCode() == KeyCode.ESCAPE && digestOverlay.isOpen()) {
                digestOverlay.close();
                dock.setDigestOpen(false);
                event.consume();
                return;
            }
            if (!event.isControlDown()) {
                return;
            }
            switch (event.getCode()) {
                case DIGIT1 -> selectByShortcut(0, event);
                case DIGIT2 -> selectByShortcut(1, event);
                case DIGIT3 -> selectByShortcut(2, event);
                case DIGIT4 -> selectByShortcut(3, event);
                case DIGIT5 -> selectByShortcut(4, event);
                case D -> {
                    toggleDigest();
                    event.consume();
                }
                default -> {
                    // Leave other Ctrl shortcuts untouched.
                }
            }
        });
    }

    /**
     * Activates the initial workspace and starts the ambient sky loop.
     */
    public void start() {
        skyPane.start();
        registry.getByIndex(0).ifPresent(this::selectModule);
    }

    /**
     * Pauses or resumes ambient sky and active module animations when the stage minimizes.
     */
    public void setWindowMinimized(boolean minimized) {
        if (minimized) {
            skyPane.stop();
            if (activeModule != null) {
                activeModule.onHide();
            }
        } else {
            skyPane.start();
            if (activeModule != null) {
                activeModule.onShow();
            }
        }
    }

    public void shutdown() {
        skyPane.stop();
        if (activeModule != null) {
            activeModule.onHide();
        }
    }

    private void buildLayout() {
        mainChrome.setPadding(new Insets(24, 32, 22, 32));
        mainChrome.setTop(buildTopBar());
        mainChrome.setCenter(workspaceViewport);
        mainChrome.setBottom(buildBottomDockBar());

        BorderPane.setMargin(workspaceViewport, new Insets(16, 0, 18, 0));

        StackPane.setAlignment(toast, Pos.TOP_CENTER);
        StackPane.setMargin(toast, new Insets(22, 0, 0, 0));

        root.getChildren().addAll(skyPane, mainChrome, digestOverlay, toast);
    }

    private HBox buildTopBar() {
        VBox greetingBox = new VBox(2);
        Label greeting = new Label(buildGreeting(LocalTime.now()));
        greeting.getStyleClass().addAll("font-serif", "type-28");
        Label dateLabel = new Label(LocalDate.now().format(HEADER_DATE_FORMAT));
        dateLabel.getStyleClass().addAll("type-12", "text-muted");
        greetingBox.getChildren().addAll(greeting, dateLabel);

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        Chip cityChip = new Chip("Dhaka", "chip-blue", null);
        Chip statusChip = new Chip("Online", "chip-mint", Color.web("#6EE7B7"));
        Chip streakChip = new Chip("0d streak", "chip-amber", null);

        motionToggleButton = new Button("Motion: On");
        motionToggleButton.getStyleClass().addAll("chip-btn", "type-12");
        motionToggleButton.setAccessibleText("Toggle Reduce Motion");
        motionToggleButton.setTooltip(new Tooltip("Toggle Reduce Motion accessibility mode"));
        motionToggleButton.setOnAction(e -> {
            boolean next = !motionSettings.isReduceMotion();
            motionSettings.setReduceMotion(next);
            toast.show(next ? "Reduce Motion enabled" : "Smooth motion enabled", next);
        });
        MotionTokens.installPressScale(motionToggleButton, motionSettings::isReduceMotion);

        themeToggleButton = new Button();
        themeToggleButton.getStyleClass().add("icon-btn");
        themeToggleButton.setAccessibleText("Toggle dark or light theme");
        themeToggleButton.setTooltip(new Tooltip("Switch Dark / Light theme"));
        themeToggleButton.setGraphic(Icons.themeIcon(true));
        themeToggleButton.setOnAction(e -> toggleTheme());
        MotionTokens.installPressScale(themeToggleButton, motionSettings::isReduceMotion);

        HBox chips = new HBox(10, cityChip, statusChip, streakChip, motionToggleButton, themeToggleButton);
        chips.setAlignment(Pos.CENTER_RIGHT);

        HBox header = new HBox(16, greetingBox, spacer, chips);
        header.setAlignment(Pos.CENTER_LEFT);
        return header;
    }

    private StackPane buildBottomDockBar() {
        StackPane dockHolder = new StackPane(dock);
        dockHolder.setAlignment(Pos.CENTER);
        return dockHolder;
    }

    private void selectByShortcut(int index, KeyEvent event) {
        registry.getByIndex(index).ifPresent(this::selectModule);
        event.consume();
    }

    public void selectModule(DayPulseModule nextModule) {
        if (nextModule == null || nextModule == activeModule) {
            return;
        }
        if (activeTransition != null) {
            activeTransition.stop();
            activeTransition = null;
        }

        DayPulseModule previous = activeModule;
        int previousIndex = activeIndex;
        int nextIndex = registry.indexOf(nextModule);
        boolean forward = previousIndex < 0 || nextIndex >= previousIndex;

        Node incomingView = nextModule.getView();
        Node outgoingView = previous != null ? previous.getView() : null;

        if (previous != null) {
            previous.onHide();
        }

        if (!workspaceViewport.getChildren().contains(incomingView)) {
            workspaceViewport.getChildren().add(incomingView);
        }

        activeModule = nextModule;
        activeIndex = nextIndex;
        dock.setActiveModuleIndex(nextIndex);
        skyPane.setCalmMode(nextIndex != 0);

        if (outgoingView == null) {
            workspaceViewport.getChildren().setAll(incomingView);
            incomingView.setOpacity(1.0);
            incomingView.setTranslateX(0.0);
            nextModule.onShow();
            return;
        }

        workspaceViewport.getChildren().setAll(outgoingView, incomingView);
        activeTransition = MotionTokens.transitionWorkspace(
                outgoingView,
                incomingView,
                forward,
                motionSettings.isReduceMotion(),
                () -> {
                    workspaceViewport.getChildren().setAll(incomingView);
                    activeTransition = null;
                    nextModule.onShow();
                });
    }

    private void toggleDigest() {
        digestOverlay.toggle();
        dock.setDigestOpen(digestOverlay.isOpen());
    }

    private void toggleTheme() {
        themeMode = (themeMode == ThemeMode.DARK) ? ThemeMode.LIGHT : ThemeMode.DARK;
        themeApplier.accept(themeMode);
        skyPane.setThemeMode(themeMode);
        digestOverlay.setThemeMode(themeMode);
        themeToggleButton.setGraphic(Icons.themeIcon(themeMode == ThemeMode.DARK));
        toast.show("Theme: " + themeMode.getDisplayName(), motionSettings.isReduceMotion());
    }

    private void updateMotionButtonText(boolean reduced) {
        motionToggleButton.setText(reduced ? "Motion: Reduced" : "Motion: On");
    }

    private static String buildGreeting(LocalTime time) {
        int hour = time.getHour();
        if (hour < 12) {
            return "Good morning";
        }
        if (hour < 17) {
            return "Good afternoon";
        }
        return "Good evening";
    }
}
