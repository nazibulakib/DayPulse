package com.daypulse.ui;

import com.daypulse.model.TemperatureUnit;
import com.daypulse.model.ThemeMode;
import com.daypulse.abstracts.AnalysisAxis;
import com.daypulse.model.FocusPhase;
import com.daypulse.model.PlayerState;
import com.daypulse.model.Station;
import com.daypulse.model.HourlyPoint;
import com.daypulse.model.WeatherCondition;
import javafx.application.Platform;
import javafx.collections.FXCollections;
import javafx.scene.Scene;
import javafx.scene.control.Label;
import javafx.scene.control.ListView;
import javafx.scene.layout.Pane;
import javafx.scene.layout.StackPane;
import javafx.util.Duration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

class MotionAndSpringTest {

    private static volatile boolean fxStarted = false;

    @BeforeAll
    static void initJavaFxToolkit() {
        try {
            CountDownLatch latch = new CountDownLatch(1);
            Platform.startup(latch::countDown);
            fxStarted = latch.await(5, TimeUnit.SECONDS);
        } catch (IllegalStateException alreadyRunning) {
            fxStarted = true;
        } catch (Throwable headless) {
            fxStarted = false;
        }
    }

    @AfterEach
    void restoreMotionState() {
        Motion.setReduceMotion(false);
        Motion.resetHeavyBudget();
    }

    @Test
    void durationTokensAndSplinesMatchContract() {
        assertEquals(90.0, Motion.INSTANT.toMillis());
        assertEquals(150.0, Motion.FAST.toMillis());
        assertEquals(250.0, Motion.BASE.toMillis());
        assertEquals(500.0, Motion.SLOW.toMillis());
        assertEquals(10, Motion.MAX_STAGGER_ITEMS);
        assertEquals(2, Motion.MAX_HEAVY_ANIMATIONS);

        assertEquals(0.0, Motion.STANDARD.interpolate(0.0, 1.0, 0.0), 1e-6);
        assertEquals(1.0, Motion.STANDARD.interpolate(0.0, 1.0, 1.0), 1e-6);
        assertEquals(0.0, Motion.DECELERATE.interpolate(0.0, 1.0, 0.0), 1e-6);
        assertEquals(1.0, Motion.DECELERATE.interpolate(0.0, 1.0, 1.0), 1e-6);
        assertEquals(0.0, Motion.ACCELERATE.interpolate(0.0, 1.0, 0.0), 1e-6);
        assertEquals(1.0, Motion.ACCELERATE.interpolate(0.0, 1.0, 1.0), 1e-6);
        assertEquals(0.0, Motion.EMPHASIZED.interpolate(0.0, 1.0, 0.0), 1e-6);
        assertEquals(1.0, Motion.EMPHASIZED.interpolate(0.0, 1.0, 1.0), 1e-6);

        // Decelerate curve starts faster than linear midpoint; accelerate starts slower.
        assertTrue(Motion.DECELERATE.interpolate(0.0, 1.0, 0.35) > 0.35);
        assertTrue(Motion.ACCELERATE.interpolate(0.0, 1.0, 0.35) < 0.35);
    }

    @Test
    void reduceMotionEnforcesInstantDurationAndSnapsCountUp() {
        Motion.setReduceMotion(false);
        assertEquals(Duration.millis(250), Motion.effectiveDuration(Motion.BASE));

        Motion.setReduceMotion(true);
        assertEquals(Motion.INSTANT, Motion.effectiveDuration(Motion.SLOW));

        AtomicInteger calls = new AtomicInteger();
        double[] latest = { -1.0 };
        Motion.countUp(0.0, 42.0, Motion.BASE, v -> {
            calls.incrementAndGet();
            latest[0] = v;
        });
        assertEquals(1, calls.get());
        assertEquals(42.0, latest[0], 1e-6);
    }

    @Test
    void criticallyDampedSpringSettlesWithoutOvershootEvenWithLargeDt() {
        Motion.SpringValue spring = new Motion.SpringValue(0.0, 20.0);
        spring.setTarget(100.0);

        double maxObserved = 0.0;
        for (int i = 0; i < 60; i++) {
            // Even feeding a large 0.5 s spike gets clamped cleanly inside SpringValue.step
            spring.step(i == 5 ? 0.50 : 0.016);
            maxObserved = Math.max(maxObserved, spring.getValue());
        }
        assertTrue(maxObserved <= 100.01, "Critically damped spring should not overshoot: " + maxObserved);
        assertTrue(spring.isSettled());
        assertEquals(100.0, spring.getValue(), 0.01);
    }

    @Test
    void heavyAnimationBudgetCapsAtTwoReleasesIdempotentlyAndBlocksUnderReduceMotion() {
        Motion.resetHeavyBudget();
        assertEquals(0, Motion.getActiveHeavyCount());
        assertTrue(Motion.canStartHeavy());

        Motion.HeavyHandle first = Motion.tryAcquireHeavy();
        assertNotNull(first);
        assertEquals(1, Motion.getActiveHeavyCount());
        assertTrue(Motion.canStartHeavy());

        Motion.HeavyHandle second = Motion.tryAcquireHeavy();
        assertNotNull(second);
        assertEquals(2, Motion.getActiveHeavyCount());
        assertFalse(Motion.canStartHeavy());

        assertNull(Motion.tryAcquireHeavy(), "Must reject 3rd concurrent heavy animation");
        assertEquals(2, Motion.getActiveHeavyCount());

        // Calling finish() twice must release only once
        first.finish();
        first.finish();
        assertEquals(1, Motion.getActiveHeavyCount());
        assertTrue(Motion.canStartHeavy());

        second.finish();
        assertEquals(0, Motion.getActiveHeavyCount());

        Motion.setReduceMotion(true);
        assertFalse(Motion.canStartHeavy());
        assertNull(Motion.tryAcquireHeavy());
        assertEquals(0, Motion.getActiveHeavyCount());
    }

    @Test
    void dockMagnificationSpringAndCurveHonorReduceMotion() throws Exception {
        assertEquals(1.25, FloatingDock.computeTargetScale(2, 2, false), 1e-6);
        assertEquals(1.12, FloatingDock.computeTargetScale(1, 2, false), 1e-6);
        assertEquals(1.04, FloatingDock.computeTargetScale(0, 2, false), 1e-6);
        assertEquals(1.00, FloatingDock.computeTargetScale(2, 2, true), 1e-6);

        // Dock omega=28.0 spring converges smoothly in ~250ms without overshoot
        Motion.SpringValue indicatorSpring = new Motion.SpringValue(44.0, 28.0);
        indicatorSpring.setTarget(120.0);
        double maxSeen = 44.0;
        for (int i = 0; i < 32; i++) {
            indicatorSpring.step(0.016);
            maxSeen = Math.max(maxSeen, indicatorSpring.getValue());
        }
        assertTrue(maxSeen <= 120.01);
        assertEquals(120.0, indicatorSpring.getValue(), 0.01);

        runOnFx(() -> {
            DockButton btn = new DockButton("Morning", "Morning Pulse", SvgIcons.sized(SvgIcons.Icon.SUN, 18), Motion::isReduceMotion);
            btn.animateMagnification(1.25, false);
            Motion.setReduceMotion(true);
            btn.animateMagnification(1.25, false);
            assertEquals(1.0, btn.getScaleX(), 1e-6);
            assertEquals(1.0, btn.getScaleY(), 1e-6);
            assertEquals(0.0, btn.getTranslateY(), 1e-6);
        });
    }

    @Test
    void sharedElementExpandResolvesSceneBoundsFallsBackCleanlyAndRespectsReduceMotion() throws Exception {
        runOnFx(() -> {
            Pane overlay = new Pane();
            StackPane src = new StackPane(new Label("S"));
            StackPane dst = new StackPane(new Label("D"));
            src.setMinSize(38, 38);
            src.setPrefSize(38, 38);
            dst.setMinSize(104, 104);
            dst.setPrefSize(104, 104);

            // Detached from Scene -> bounds cannot resolve, must fall back safely without throw
            assertFalse(Motion.canResolveSharedBounds(overlay, src, dst));
            AtomicBoolean fallbackCalled = new AtomicBoolean(false);
            Motion.sharedElementExpand(overlay, null, dst, null, Motion.BASE, () -> fallbackCalled.set(true));
            assertEquals(0, Motion.getActiveHeavyCount());

            // Attached to laid-out Scene -> bounds resolve cleanly
            StackPane root = new StackPane(src, dst, overlay);
            Scene scene = new Scene(root, 400, 300);
            root.applyCss();
            root.layout();
            assertNotNull(scene);
            assertTrue(Motion.canResolveSharedBounds(overlay, src, dst));

            // Under Reduce Motion, skips flying clone and uses zero heavy slots
            Motion.setReduceMotion(true);
            StackPane preview = new StackPane();
            Motion.sharedElementExpand(overlay, src, dst, preview, Motion.BASE, null);
            assertFalse(overlay.getChildren().contains(preview));
            assertEquals(0, Motion.getActiveHeavyCount());

            // Normal mode launches shared-element transition within heavy budget
            Motion.setReduceMotion(false);
            Motion.sharedElementExpand(overlay, src, dst, preview, Motion.BASE, null);
            assertTrue(overlay.getChildren().contains(preview));
            assertEquals(1, Motion.getActiveHeavyCount());
            Motion.resetHeavyBudget();
        });
    }

    @Test
    void staggerListViewRunsOnlyOnFirstNonEmptyLoadAndSkipsUnderReduceMotion() throws Exception {
        runOnFx(() -> {
            ListView<String> lv = new ListView<>();
            Set<String> revealed = new HashSet<>();

            // Empty list does not consume first-load reveal
            Motion.staggerListViewOnFirstLoad(lv, revealed, "forYou");
            assertFalse(revealed.contains("forYou"));

            // Non-empty first load marks revealed key once; subsequent refreshes skip
            lv.setItems(FXCollections.observableArrayList("Radio Dhaka", "SomaFM", "Jazz24"));
            StackPane root = new StackPane(lv);
            new Scene(root, 300, 240);
            root.applyCss();
            root.layout();

            Motion.staggerListViewOnFirstLoad(lv, revealed, "forYou");
            assertTrue(revealed.contains("forYou"));
            Motion.staggerListViewOnFirstLoad(lv, revealed, "forYou");
            assertEquals(1, revealed.size());

            // Under Reduce Motion, returns early without queueing stagger transitions
            Motion.setReduceMotion(true);
            Motion.staggerListViewOnFirstLoad(lv, revealed, "history");
            assertFalse(revealed.contains("history"));
        });
    }

    @Test
    void workspaceTransitionAndChartRenderersRespectReduceMotionWithoutLeakingTimers() throws Exception {
        runOnFx(() -> {
            int baselineListeners = FrameClock.getInstance().getRegisteredCount();

            StackPane outPane = new StackPane(new Label("Out"));
            StackPane inPane = new StackPane(new Label("In"));
            Motion.setReduceMotion(true);
            MotionTokens.transitionWorkspace(outPane, inPane, true, false, null);
            assertEquals(0.0, inPane.getTranslateX(), 1e-6);
            assertEquals(1.0, inPane.getScaleX(), 1e-6);
            assertEquals(0, Motion.getActiveHeavyCount());

            FocusRingCanvas ring = new FocusRingCanvas();
            ring.startAnimation();
            ring.update(0.5, "12:30", FocusPhase.FOCUS, true, false, ThemeMode.DARK);
            ring.stopAnimation();

            TuningDialCanvas dial = new TuningDialCanvas();
            Station dhaka = new Station("1", "Dhaka FM", "https://example.org/stream", "", "", "BD", "bengali", "pop", "MP3", 128, 100, true);
            dial.startAnimation();
            dial.updateState(dhaka, PlayerState.BUFFERING, false, ThemeMode.DARK);
            dial.stopAnimation();

            StripChart strip = new StripChart();
            LocalDateTime now = LocalDateTime.of(2026, 6, 15, 9, 0);
            strip.setData(List.of(
                    new HourlyPoint(now, 28.0, 10, 4.0, WeatherCondition.CLEAR, 20, 12.0, 45),
                    new HourlyPoint(now.plusHours(1), 30.0, 20, 5.0, WeatherCondition.CLEAR, 25, 14.0, 50)
            ), TemperatureUnit.CELSIUS, true, ThemeMode.DARK, false);

            RadarChartCanvas radar = new RadarChartCanvas();
            radar.updateData(List.of(
                    new AnalysisAxis.AxisResult("hedge", "Hedging", 62.0, "Balanced", List.of("reportedly"))
            ), ThemeMode.DARK, false);

            assertEquals(baselineListeners, FrameClock.getInstance().getRegisteredCount(),
                    "Reduce Motion + stopAnimation must leave zero lingering FrameClock listeners");

            // MiniPlayer wave -> hover volume swap contract
            com.daypulse.logic.PlayerEngine engine = new com.daypulse.logic.PlayerEngine(
                    new com.daypulse.logic.FakeAudioBackend(),
                    new com.daypulse.logic.AppEventBus(),
                    java.time.Clock.systemUTC(),
                    null,
                    Runnable::run);
            try {
                MiniPlayer mini = new MiniPlayer(engine, () -> false, () -> {});
                assertFalse(mini.isShowingVolumeSlider(), "MiniPlayer must show live wave when not hovered");
                mini.update(PlayerState.PLAYING, dhaka, 0.75, false, true);
                assertTrue(mini.isVisible(), "MiniPlayer must become visible outside SoundPulse when playing");
                com.daypulse.ui.ModernSlider miniVol =
                        (com.daypulse.ui.ModernSlider) mini.lookup(".modern-slider");
                assertNotNull(miniVol, "MiniPlayer must embed a ModernSlider volume control");
                miniVol.setValue(0.30);
                assertEquals(0.30, engine.getVolume(), 1e-4, "MiniPlayer volume slider must drive PlayerEngine volume");
                engine.setVolume(0.62);
                assertEquals(0.62, miniVol.getValue(), 1e-4, "External PlayerEngine volume change must sync MiniPlayer slider");
                mini.update(PlayerState.PLAYING, dhaka, 0.62, true, true);
                assertEquals(baselineListeners, FrameClock.getInstance().getRegisteredCount(),
                        "Hidden MiniPlayer under Reduce Motion must not leak FrameClock listeners");
            } finally {
                engine.shutdown();
            }
        });
    }

    private static void runOnFx(Runnable task) throws Exception {
        if (!fxStarted) {
            return;
        }
        if (Platform.isFxApplicationThread()) {
            task.run();
            return;
        }
        CountDownLatch latch = new CountDownLatch(1);
        AtomicReference<Throwable> err = new AtomicReference<>();
        Platform.runLater(() -> {
            try {
                task.run();
            } catch (Throwable t) {
                err.set(t);
            } finally {
                latch.countDown();
            }
        });
        assertTrue(latch.await(10, TimeUnit.SECONDS), "Timed out waiting for FX thread");
        if (err.get() != null) {
            if (err.get() instanceof Exception ex) {
                throw ex;
            }
            throw new RuntimeException(err.get());
        }
    }
}
