package com.daypulse.ui;

import com.daypulse.ui.controls.IconButton;
import com.daypulse.ui.controls.SvgIcons;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

import java.util.Locale;

/**
 * Dev-only floating performance HUD toggled with {@code Ctrl+Shift+F} or via Dev/Demo Panel.
 * Displays rolling FPS, average/P99/worst frame times, drop counters, active Prism pipeline,
 * and a prominent warning whenever JavaFX falls back to CPU software rendering.
 */
public class PerfHudOverlay extends VBox {

    private final Label fpsLabel = new Label("FPS: --");
    private final Label frameTimesLabel = new Label("Avg: -- ms · P99: -- ms · Worst: -- ms");
    private final Label dropsLabel = new Label(">20ms: 0 · >50ms: 0 · Frames: 0");
    private final Label pipelineLabel = new Label("Pipeline: Detecting...");
    private final Label softwareBanner = new Label(
            "SOFTWARE RENDERING FALLBACK ACTIVE — hardware GPU unavailable; smoothness will suffer");

    private double uiUpdateAccum = 0.0;
    private boolean open = false;
    private final FrameClock.FrameListener frameListener;

    public PerfHudOverlay() {
        super(6);
        getStyleClass().add("perf-hud");
        setMaxWidth(380);
        setMaxHeight(USE_PREF_SIZE);
        setPadding(new Insets(10, 14, 10, 14));
        setVisible(false);
        setManaged(false);
        setPickOnBounds(true);

        buildUi();

        frameListener = (dt, nowNanos) -> {
            uiUpdateAccum += dt;
            if (uiUpdateAccum >= 0.25) {
                uiUpdateAccum = 0.0;
                refreshMetrics();
            }
        };
    }

    private void buildUi() {
        Chip badge = new Chip("Perf HUD", "chip-blue", null);
        badge.setMinWidth(USE_PREF_SIZE);

        Label shortcut = new Label("Ctrl+Shift+F");
        shortcut.getStyleClass().addAll("type-12", "text-muted");
        shortcut.setMinWidth(USE_PREF_SIZE);

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        Button resetBtn = new Button("Reset");
        resetBtn.getStyleClass().addAll("chip-btn", "type-12");
        resetBtn.setMinWidth(USE_PREF_SIZE);
        resetBtn.setOnAction(e -> {
            FrameClock.getInstance().getPerfTracker().reset();
            refreshMetrics();
        });

        IconButton closeBtn = new IconButton(SvgIcons.Icon.CLOSE, "Close Performance HUD", "Close (Ctrl+Shift+F)");
        closeBtn.setOnAction(e -> close());

        HBox header = new HBox(8, badge, shortcut, spacer, resetBtn, closeBtn);
        header.setAlignment(Pos.CENTER_LEFT);

        fpsLabel.getStyleClass().add("type-16");
        fpsLabel.setStyle("-fx-font-weight: bold;");
        fpsLabel.setMinHeight(Region.USE_PREF_SIZE);

        frameTimesLabel.getStyleClass().addAll("type-12", "text-muted");
        frameTimesLabel.setWrapText(true);
        frameTimesLabel.setMinHeight(Region.USE_PREF_SIZE);

        dropsLabel.getStyleClass().addAll("type-12", "text-subtle");
        dropsLabel.setWrapText(true);
        dropsLabel.setMinHeight(Region.USE_PREF_SIZE);

        pipelineLabel.getStyleClass().addAll("type-12", "text-muted");
        pipelineLabel.setWrapText(true);
        pipelineLabel.setMinHeight(Region.USE_PREF_SIZE);

        softwareBanner.getStyleClass().addAll("perf-hud-warn", "type-12");
        softwareBanner.setWrapText(true);
        softwareBanner.setMinHeight(Region.USE_PREF_SIZE);
        softwareBanner.setVisible(false);
        softwareBanner.setManaged(false);

        getChildren().addAll(header, fpsLabel, frameTimesLabel, dropsLabel, pipelineLabel, softwareBanner);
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
        if (open) {
            return;
        }
        open = true;
        uiUpdateAccum = 0.25;
        setVisible(true);
        setManaged(true);
        FrameClock.getInstance().register(frameListener);
        refreshMetrics();
    }

    public void close() {
        if (!open) {
            return;
        }
        open = false;
        FrameClock.getInstance().unregister(frameListener);
        setVisible(false);
        setManaged(false);
    }

    public void refreshMetrics() {
        PerfTracker tracker = FrameClock.getInstance().getPerfTracker();
        PerfTracker.PerfSnapshot snap = tracker.rollingSnapshot();
        PrismDiagnostics.PipelineReport pipe = PrismDiagnostics.getReport();

        if (snap.sampleCount() == 0) {
            fpsLabel.setText("FPS: sampling...");
            frameTimesLabel.setText("Avg: -- ms · P99: -- ms · Worst: -- ms");
        } else {
            fpsLabel.setText(String.format(Locale.ROOT, "%.1f FPS (rolling %d frames)",
                    snap.rollingFps(), snap.sampleCount()));
            frameTimesLabel.setText(String.format(Locale.ROOT,
                    "Avg: %.2f ms · P99: %.2f ms · Worst: %.2f ms",
                    snap.avgMs(), snap.p99Ms(), snap.worstMs()));
        }
        dropsLabel.setText(String.format(Locale.ROOT,
                "Session >20ms: %d · >50ms: %d · Total: %d",
                tracker.getSessionOver20Ms(), tracker.getSessionOver50Ms(), tracker.getTotalSessionFrames()));

        pipelineLabel.setText("Prism: " + pipe.badgeSummary());

        boolean sw = pipe.softwareFallback();
        softwareBanner.setVisible(sw);
        softwareBanner.setManaged(sw);
        if (sw) {
            if (!getStyleClass().contains("perf-hud-danger")) {
                getStyleClass().add("perf-hud-danger");
            }
        } else {
            getStyleClass().remove("perf-hud-danger");
        }
    }
}
