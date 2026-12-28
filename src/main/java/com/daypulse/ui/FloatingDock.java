package com.daypulse.ui;

import com.daypulse.abstracts.DayPulseModule;
import javafx.application.Platform;
import javafx.geometry.Pos;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/**
 * Floating bottom-center dock containing workspace buttons and the Daily Digest button.
 * Supports spring-based hover magnification (1.0 to 1.25 with neighbor falloff) and a spring-morphing
 * active indicator pill sliding smoothly between items.
 */
public class FloatingDock extends StackPane {

    public static final double MAX_MAGNIFICATION = 1.25;
    public static final double FIRST_NEIGHBOR_SCALE = 1.12;
    public static final double SECOND_NEIGHBOR_SCALE = 1.04;

    private final List<DockButton> allButtons = new ArrayList<>();
    private final List<DayPulseModule> modules = new ArrayList<>();
    private final Region activeIndicator = new Region();
    private final HBox buttonRow = new HBox(8);
    private final BooleanSupplier reduceMotion;
    private int activeIndex = 0;

    private final Motion.SpringValue indicatorXSpring = new Motion.SpringValue(0.0, 28.0);
    private final Motion.SpringValue indicatorWidthSpring = new Motion.SpringValue(40.0, 28.0);
    private final FrameClock.FrameListener indicatorFrameListener = this::onIndicatorFrame;
    private boolean indicatorAnimating = false;
    private boolean indicatorPrimed = false;
    private double activeIndicatorHeight = 40.0;

    public FloatingDock(
            List<DayPulseModule> workspaceModules,
            BooleanSupplier reduceMotion,
            Consumer<DayPulseModule> onSelectModule,
            Runnable onToggleDigest) {
        this(workspaceModules, reduceMotion, onSelectModule, onToggleDigest, () -> {
        });
    }

    public FloatingDock(
            List<DayPulseModule> workspaceModules,
            BooleanSupplier reduceMotion,
            Consumer<DayPulseModule> onSelectModule,
            Runnable onToggleDigest,
            Runnable onToggleAi) {
        this.reduceMotion = reduceMotion;
        this.modules.addAll(workspaceModules);

        getStyleClass().add("dock-pill");
        setMaxSize(USE_PREF_SIZE, USE_PREF_SIZE);
        setAlignment(Pos.CENTER_LEFT);

        activeIndicator.getStyleClass().add("dock-indicator");
        activeIndicator.setManaged(false);
        activeIndicator.setMouseTransparent(true);
        activeIndicator.setVisible(false);
        activeIndicator.resize(40, 40);

        buttonRow.setAlignment(Pos.CENTER);

        for (int i = 0; i < modules.size(); i++) {
            DayPulseModule module = modules.get(i);
            final int buttonIndex = i;
            String shortcutHint = module.getTitle() + " (Ctrl+" + (i + 1) + ")";
            String shortLabel = shortTabLabelFor(module);
            DockButton btn = new DockButton(shortLabel, module.getTitle(), shortcutHint, module.createIcon(), reduceMotion);
            btn.setOnAction(e -> onSelectModule.accept(module));
            btn.setOnMouseEntered(e -> updateMagnification(buttonIndex));
            allButtons.add(btn);
            buttonRow.getChildren().add(btn);
        }

        setOnMouseExited(e -> resetMagnification());

        getChildren().addAll(activeIndicator, buttonRow);

        sceneProperty().addListener((obs, ov, nv) -> {
            if (nv == null) {
                stopIndicatorLoop();
            }
        });

        widthProperty().addListener((obs, o, n) -> {
            // Pill indicator renders directly inside active DockButton for pixel-exact alignment.
        });
        Platform.runLater(() -> {
            setActiveModuleIndex(0);
            layout();
        });
    }

    private static String shortTabLabelFor(DayPulseModule module) {
        if (module == null || module.getId() == null) {
            return "";
        }
        switch (module.getId()) {
            case "morning-pulse":
                return "Morning";
            case "veriread":
                return "News";
            case "cookshift":
                return "Cook";
            case "focus":
            case "vitality":
                return "Focus";
            case "soundpulse":
                return "Radio";
            default:
                return module.getTitle();
        }
    }

    /**
     * Pure magnification curve calculation: 1.25 on hovered item, neighbor falloff 1.12 and 1.04,
     * and fixed 1.0 when Reduce Motion is enabled or nothing is hovered.
     */
    public static double computeTargetScale(int index, int hoveredIndex, boolean reduceMotion) {
        if (reduceMotion || hoveredIndex < 0) {
            return 1.0;
        }
        int distance = Math.abs(index - hoveredIndex);
        switch (distance) {
            case 0:
                return MAX_MAGNIFICATION;
            case 1:
                return FIRST_NEIGHBOR_SCALE;
            case 2:
                return SECOND_NEIGHBOR_SCALE;
            default:
                return 1.0;
        }
    }

    /**
     * Highlights the active workspace button and morphs the indicator pill smoothly via spring physics.
     */
    public void setActiveModuleIndex(int index) {
        if (index < 0 || index >= modules.size()) {
            return;
        }
        this.activeIndex = index;
        for (int i = 0; i < modules.size(); i++) {
            allButtons.get(i).setActive(i == index);
        }
        allButtons.get(index).animateMagnification(1.0, true);
        Platform.runLater(() -> {
            applyCss();
            layout();
        });
    }

    /**
     * Retained for shell controller compatibility now that Daily Digest lives in the utility pill.
     */
    public void setDigestOpen(boolean open) {
    }

    /**
     * Retained for shell controller compatibility now that DayPulse AI lives in the utility pill.
     */
    public void setAiOpen(boolean open) {
    }

    private void updateMagnification(int hoveredIndex) {
        boolean reduced = reduceMotion.getAsBoolean() || Motion.isReduceMotion();
        for (int i = 0; i < allButtons.size(); i++) {
            double scale = (i == activeIndex) ? 1.0 : computeTargetScale(i, hoveredIndex, reduced);
            allButtons.get(i).animateMagnification(scale, reduced);
        }
    }

    public void resetMagnification() {
        boolean reduced = reduceMotion.getAsBoolean() || Motion.isReduceMotion();
        for (DockButton btn : allButtons) {
            btn.animateMagnification(1.0, reduced);
        }
    }

    /**
     * Dev benchmark helper sweeping hover magnification across dock items without synthetic mouse injection.
     */
    public void sweepHoverForBenchmark(int index) {
        if (index < 0 || index >= allButtons.size()) {
            resetMagnification();
        } else {
            updateMagnification(index);
        }
    }

    private void moveIndicatorTo(int index, boolean reduced) {
        if (index < 0 || index >= modules.size()) {
            return;
        }
        DockButton target = allButtons.get(index);
        double w = target.getWidth();
        double h = target.getHeight();
        if (w <= 0 || h <= 0) {
            return;
        }
        double targetX = buttonRow.getLayoutX() + target.getLayoutX();
        double targetY = buttonRow.getLayoutY() + target.getLayoutY();
        activeIndicatorHeight = h;
        activeIndicator.setLayoutX(0.0);
        activeIndicator.setLayoutY(targetY);

        if (!indicatorPrimed || reduced || Motion.isReduceMotion() || getScene() == null) {
            indicatorPrimed = true;
            stopIndicatorLoop();
            indicatorXSpring.snapTo(targetX);
            indicatorWidthSpring.snapTo(w);
            activeIndicator.resize(w, h);
            activeIndicator.setTranslateX(targetX);
            Motion.clearSpeedCache(activeIndicator);
            return;
        }

        indicatorXSpring.setTarget(targetX);
        indicatorWidthSpring.setTarget(w);
        Motion.enableSpeedCache(activeIndicator);
        startIndicatorLoop();
    }

    private void snapIndicatorTo(int index) {
        moveIndicatorTo(index, true);
    }

    private void startIndicatorLoop() {
        if (!indicatorAnimating) {
            indicatorAnimating = true;
            FrameClock.getInstance().register(indicatorFrameListener);
        }
    }

    private void stopIndicatorLoop() {
        if (indicatorAnimating) {
            indicatorAnimating = false;
            FrameClock.getInstance().unregister(indicatorFrameListener);
            Motion.clearSpeedCache(activeIndicator);
        }
    }

    private void onIndicatorFrame(double dtSeconds, long nowNanos) {
        boolean movingX = indicatorXSpring.step(dtSeconds);
        boolean movingW = indicatorWidthSpring.step(dtSeconds);
        activeIndicator.resize(Math.max(8.0, indicatorWidthSpring.getValue()), activeIndicatorHeight);
        activeIndicator.setTranslateX(indicatorXSpring.getValue());
        if (!movingX && !movingW) {
            stopIndicatorLoop();
        }
    }
}
