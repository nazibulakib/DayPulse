package com.daypulse.ui;

import com.daypulse.core.DayPulseModule;
import com.daypulse.ui.controls.SvgIcons;
import javafx.animation.KeyFrame;
import javafx.animation.KeyValue;
import javafx.animation.Timeline;
import javafx.application.Platform;
import javafx.geometry.Pos;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.util.Duration;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/**
 * Floating bottom-center dock containing workspace buttons and the Daily Digest button.
 * Supports smooth hover magnification (1.0 to 1.25 with neighbor falloff) and a sliding
 * active indicator pill.
 */
public class FloatingDock extends StackPane {

    public static final double MAX_MAGNIFICATION = 1.25;
    public static final double FIRST_NEIGHBOR_SCALE = 1.12;
    public static final double SECOND_NEIGHBOR_SCALE = 1.04;

    private final List<DockButton> allButtons = new ArrayList<>();
    private final List<DayPulseModule> modules = new ArrayList<>();
    private final Region activeIndicator = new Region();
    private final HBox buttonRow = new HBox(10);
    private final BooleanSupplier reduceMotion;
    private DockButton digestButton;
    private int activeIndex = 0;
    private Timeline indicatorTimeline;

    public FloatingDock(
            List<DayPulseModule> workspaceModules,
            BooleanSupplier reduceMotion,
            Consumer<DayPulseModule> onSelectModule,
            Runnable onToggleDigest) {
        this.reduceMotion = reduceMotion;
        this.modules.addAll(workspaceModules);

        getStyleClass().add("dock-pill");
        setMaxSize(USE_PREF_SIZE, USE_PREF_SIZE);
        setAlignment(Pos.CENTER_LEFT);

        activeIndicator.getStyleClass().add("dock-indicator");
        activeIndicator.setManaged(false);
        activeIndicator.setMouseTransparent(true);
        activeIndicator.resize(44, 44);

        buttonRow.setAlignment(Pos.CENTER);

        for (int i = 0; i < modules.size(); i++) {
            DayPulseModule module = modules.get(i);
            final int buttonIndex = i;
            String shortcutHint = module.getTitle() + " (Ctrl+" + (i + 1) + ")";
            DockButton btn = new DockButton(module.getTitle(), shortcutHint, module.createIcon(), reduceMotion);
            btn.setOnAction(e -> onSelectModule.accept(module));
            btn.setOnMouseEntered(e -> updateMagnification(buttonIndex));
            allButtons.add(btn);
            buttonRow.getChildren().add(btn);
        }

        Region separator = new Region();
        separator.getStyleClass().add("dock-separator");
        buttonRow.getChildren().add(separator);

        final int digestIndex = allButtons.size();
        digestButton = new DockButton(
                "Daily Digest",
                "Daily Digest (Ctrl+D)",
                SvgIcons.sized(SvgIcons.Icon.BOOK_OPEN, 20),
                reduceMotion);
        digestButton.setOnAction(e -> onToggleDigest.run());
        digestButton.setOnMouseEntered(e -> updateMagnification(digestIndex));
        allButtons.add(digestButton);
        buttonRow.getChildren().add(digestButton);

        setOnMouseExited(e -> resetMagnification());

        getChildren().addAll(activeIndicator, buttonRow);

        widthProperty().addListener((obs, o, n) -> Platform.runLater(() -> snapIndicatorTo(activeIndex)));
        Platform.runLater(() -> {
            setActiveModuleIndex(0);
            snapIndicatorTo(0);
        });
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
        return switch (distance) {
            case 0 -> MAX_MAGNIFICATION;
            case 1 -> FIRST_NEIGHBOR_SCALE;
            case 2 -> SECOND_NEIGHBOR_SCALE;
            default -> 1.0;
        };
    }

    /**
     * Highlights the active workspace button and slides the indicator pill smoothly.
     */
    public void setActiveModuleIndex(int index) {
        if (index < 0 || index >= modules.size()) {
            return;
        }
        this.activeIndex = index;
        for (int i = 0; i < modules.size(); i++) {
            allButtons.get(i).setActive(i == index);
        }
        Platform.runLater(() -> moveIndicatorTo(index, reduceMotion.getAsBoolean()));
    }

    /**
     * Updates the visual active highlight on the Daily Digest trigger button.
     */
    public void setDigestOpen(boolean open) {
        if (digestButton != null) {
            digestButton.setActive(open);
        }
    }

    private void updateMagnification(int hoveredIndex) {
        boolean reduced = reduceMotion.getAsBoolean();
        for (int i = 0; i < allButtons.size(); i++) {
            double scale = computeTargetScale(i, hoveredIndex, reduced);
            allButtons.get(i).animateMagnification(scale, reduced);
        }
    }

    public void resetMagnification() {
        boolean reduced = reduceMotion.getAsBoolean();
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
        if (target.getWidth() <= 0) {
            return;
        }
        double targetX = buttonRow.getLayoutX() + target.getLayoutX();
        double targetY = buttonRow.getLayoutY() + target.getLayoutY();
        activeIndicator.resize(target.getWidth(), target.getHeight());
        activeIndicator.setLayoutX(0.0);
        activeIndicator.setLayoutY(targetY);

        if (indicatorTimeline != null) {
            indicatorTimeline.stop();
        }
        if (reduced || Motion.isReduceMotion()) {
            activeIndicator.setTranslateX(targetX);
            Motion.clearSpeedCache(activeIndicator);
            return;
        }

        Motion.enableSpeedCache(activeIndicator);
        indicatorTimeline = new Timeline(
                new KeyFrame(Motion.BASE,
                        new KeyValue(activeIndicator.translateXProperty(), targetX, Motion.EMPHASIZED)
                )
        );
        indicatorTimeline.setOnFinished(e -> Motion.clearSpeedCache(activeIndicator));
        indicatorTimeline.play();
    }

    private void snapIndicatorTo(int index) {
        moveIndicatorTo(index, true);
    }
}
