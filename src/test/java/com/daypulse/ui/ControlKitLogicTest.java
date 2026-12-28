package com.daypulse.ui;

import javafx.application.Platform;
import javafx.geometry.NodeOrientation;
import javafx.geometry.Orientation;
import javafx.scene.Group;
import javafx.scene.control.Label;
import javafx.scene.input.KeyCode;
import javafx.scene.layout.StackPane;
import javafx.scene.shape.SVGPath;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

class ControlKitLogicTest {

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
    void resetMotion() {
        Motion.setReduceMotion(false);
    }

    @Test
    void modernSliderClampAndTickSnapWorkAccurately() {
        assertEquals(0.0, ModernSlider.snapAndClamp(-15.0, 0.0, 100.0, false, 10.0, 0), 1e-6);
        assertEquals(100.0, ModernSlider.snapAndClamp(150.0, 0.0, 100.0, false, 10.0, 0), 1e-6);
        assertEquals(42.5, ModernSlider.snapAndClamp(42.5, 0.0, 100.0, false, 10.0, 0), 1e-6);

        // Major unit 2 with 1 minor tick => step size 1.0
        assertEquals(7.0, ModernSlider.snapAndClamp(6.6, 0.0, 10.0, true, 2.0, 1), 1e-6);
        // Major unit 5 with 0 minor ticks => step size 5.0
        assertEquals(15.0, ModernSlider.snapAndClamp(13.2, 0.0, 20.0, true, 5.0, 0), 1e-6);
        // Inverted bounds guard
        assertEquals(5.0, ModernSlider.snapAndClamp(2.0, 5.0, 5.0, false, 1.0, 0), 1e-6);
    }

    @Test
    void modernSliderCoordinateMappingHandlesHorizontalVerticalAndRtl() {
        assertEquals(0.0, ModernSlider.computeRatioForCoordinate(10, 10, 100, Orientation.HORIZONTAL, false), 1e-6);
        assertEquals(0.75, ModernSlider.computeRatioForCoordinate(85, 10, 100, Orientation.HORIZONTAL, false), 1e-6);
        assertEquals(1.0, ModernSlider.computeRatioForCoordinate(160, 10, 100, Orientation.HORIZONTAL, false), 1e-6);

        // RTL reverses horizontal coordinates
        assertEquals(0.25, ModernSlider.computeRatioForCoordinate(85, 10, 100, Orientation.HORIZONTAL, true), 1e-6);

        // Vertical EQ slider increases upward (lower Y = higher ratio)
        assertEquals(1.0, ModernSlider.computeRatioForCoordinate(10, 10, 100, Orientation.VERTICAL, false), 1e-6);
        assertEquals(0.25, ModernSlider.computeRatioForCoordinate(85, 10, 100, Orientation.VERTICAL, false), 1e-6);
    }

    @Test
    void modernSliderKeyboardNavigationRespectsRtlAndDisabledState() throws Exception {
        runOnFx(() -> {
            ModernSlider slider = new ModernSlider(0, 100, 50);
            slider.setMajorTickUnit(10);
            slider.setMinorTickCount(0);
            slider.setSnapToTicks(true);

            assertTrue(slider.handleKey(KeyCode.RIGHT));
            assertEquals(60.0, slider.getValue(), 1e-6);
            assertTrue(slider.handleKey(KeyCode.HOME));
            assertEquals(0.0, slider.getValue(), 1e-6);
            assertTrue(slider.handleKey(KeyCode.END));
            assertEquals(100.0, slider.getValue(), 1e-6);
            assertTrue(slider.handleKey(KeyCode.PAGE_DOWN));
            assertTrue(slider.getValue() < 100.0);

            slider.setNodeOrientation(NodeOrientation.RIGHT_TO_LEFT);
            slider.setValue(50.0);
            assertTrue(slider.handleKey(KeyCode.RIGHT));
            assertEquals(40.0, slider.getValue(), 1e-6);
            assertTrue(slider.handleKey(KeyCode.LEFT));
            assertEquals(50.0, slider.getValue(), 1e-6);

            slider.setDisable(true);
            assertFalse(slider.handleKey(KeyCode.UP));
            assertEquals(50.0, slider.getValue(), 1e-6);
        });
    }

    @Test
    void rangeSliderEnforcesGapBoundsSnapAndKeyboardInBothOrientations() throws Exception {
        runOnFx(() -> {
            RangeSlider range = new RangeSlider(0, 40, 15, 25);
            range.setMinGap(4);
            range.setSnapStep(1);
            range.setUnitSuffix(" °C");

            assertEquals("15 °C", range.formatReadout(15.0));
            assertEquals("15.5 °C", range.formatReadout(15.5));

            // Attempt crossing thumbs: low must stop at high - minGap = 21
            assertEquals(21.0, range.clampLow(30.0), 1e-6);
            assertEquals(19.0, range.clampHigh(10.0), 1e-6);

            range.setLowValue(23.2);
            assertEquals(21.0, range.getLowValue(), 1e-6);

            range.setRange(-5, 60);
            assertEquals(0.0, range.getLowValue(), 1e-6);
            assertEquals(40.0, range.getHighValue(), 1e-6);

            range.setRange(14, 24);
            assertTrue(range.handleKey(KeyCode.RIGHT, false));
            assertEquals(15.0, range.getLowValue(), 1e-6);
            assertTrue(range.handleKey(KeyCode.HOME, true));
            assertEquals(19.0, range.getHighValue(), 1e-6);

            // RTL flips horizontal thumb keys
            range.setNodeOrientation(NodeOrientation.RIGHT_TO_LEFT);
            assertTrue(range.handleKey(KeyCode.LEFT, true));
            assertEquals(20.0, range.getHighValue(), 1e-6);
        });
    }

    @Test
    void toggleSwitchThumbOffsetAndPropertiesBehaveCleanly() throws Exception {
        assertEquals(3.0, ToggleSwitch.thumbOffsetX(42, 18, 3, 0.0, false), 1e-6);
        assertEquals(21.0, ToggleSwitch.thumbOffsetX(42, 18, 3, 1.0, false), 1e-6);
        assertEquals(21.0, ToggleSwitch.thumbOffsetX(42, 18, 3, 0.0, true), 1e-6);
        assertEquals(3.0, ToggleSwitch.thumbOffsetX(42, 18, 3, 1.0, true), 1e-6);

        runOnFx(() -> {
            ToggleSwitch ts = new ToggleSwitch("Auto crossfade");
            ts.setAccentTone(ModernSlider.AccentTone.MINT);
            assertTrue(ts.getStyleClass().contains("slider-accent-mint"));
            assertFalse(ts.isSelected());
            javafx.scene.Scene sc = new javafx.scene.Scene(new javafx.scene.layout.StackPane(ts), 240, 80);
            ts.applyCss();
            ts.layout();

            // Mouse press + release inside control bounds must toggle selection via custom skin.
            javafx.scene.input.MouseEvent press = new javafx.scene.input.MouseEvent(
                    javafx.scene.input.MouseEvent.MOUSE_PRESSED, 16, 12, 16, 12,
                    javafx.scene.input.MouseButton.PRIMARY, 1,
                    false, false, false, false, true, false, false, true, false, true, null);
            javafx.scene.input.MouseEvent release = new javafx.scene.input.MouseEvent(
                    javafx.scene.input.MouseEvent.MOUSE_RELEASED, 16, 12, 16, 12,
                    javafx.scene.input.MouseButton.PRIMARY, 1,
                    false, false, false, false, false, false, false, true, false, true, null);
            ts.fireEvent(press);
            ts.fireEvent(release);
            assertTrue(ts.isSelected(), "Primary mouse click must enable ToggleSwitch");

            // Space key press + release must toggle selection back off.
            javafx.scene.input.KeyEvent spacePress = new javafx.scene.input.KeyEvent(
                    javafx.scene.input.KeyEvent.KEY_PRESSED, " ", " ", KeyCode.SPACE,
                    false, false, false, false);
            javafx.scene.input.KeyEvent spaceRelease = new javafx.scene.input.KeyEvent(
                    javafx.scene.input.KeyEvent.KEY_RELEASED, " ", " ", KeyCode.SPACE,
                    false, false, false, false);
            ts.fireEvent(spacePress);
            ts.fireEvent(spaceRelease);
            assertFalse(ts.isSelected(), "Spacebar must toggle ToggleSwitch back off");
        });
    }

    @Test
    void segmentedControlNavigationAndSelectionWork() throws Exception {
        assertEquals(1, SegmentedControl.nextIndexForKey(0, 3, KeyCode.RIGHT, false));
        assertEquals(2, SegmentedControl.nextIndexForKey(2, 3, KeyCode.RIGHT, false));
        assertEquals(0, SegmentedControl.nextIndexForKey(2, 3, KeyCode.HOME, false));
        assertEquals(2, SegmentedControl.nextIndexForKey(0, 3, KeyCode.END, false));
        assertEquals(0, SegmentedControl.nextIndexForKey(1, 3, KeyCode.RIGHT, true));

        runOnFx(() -> {
            SegmentedControl<String> seg = new SegmentedControl<>(List.of(
                    new SegmentedControl.Segment<>("a", "First"),
                    new SegmentedControl.Segment<>("b", "Second"),
                    new SegmentedControl.Segment<>("c", "Third")
            ));
            assertEquals(0, seg.getSelectedIndex());
            assertEquals("a", seg.getSelectedValue());

            seg.setSelectedValue("c");
            assertEquals(2, seg.getSelectedIndex());
            assertEquals("c", seg.getSelectedValue());
        });
    }

    @Test
    void animatedTabsSkipsDisabledTabsAndSelectsCleanly() throws Exception {
        boolean[] disabled = {false, true, false, true};
        assertEquals(2, AnimatedTabs.nextEnabledIndex(0, disabled, KeyCode.RIGHT, false));
        assertEquals(2, AnimatedTabs.nextEnabledIndex(2, disabled, KeyCode.RIGHT, false));
        assertEquals(2, AnimatedTabs.nextEnabledIndex(0, disabled, KeyCode.END, false));
        assertEquals(2, AnimatedTabs.nextEnabledIndex(3, disabled, KeyCode.LEFT, false));
        assertEquals(0, AnimatedTabs.nextEnabledIndex(2, disabled, KeyCode.LEFT, false));
        assertEquals(2, AnimatedTabs.nextEnabledIndex(0, disabled, KeyCode.LEFT, true));

        runOnFx(() -> {
            AnimatedTabs tabs = new AnimatedTabs();
            tabs.setTabs(List.of(
                    new AnimatedTabs.TabSpec("one", "One", new Label("1")),
                    new AnimatedTabs.TabSpec("two", "Two", new Label("2")),
                    new AnimatedTabs.TabSpec("three", "Three", new Label("3"))
            ));
            tabs.setTabDisable(1, true);
            tabs.selectTab("two");
            assertEquals("one", tabs.getSelectedTabId());
            tabs.selectTab("three");
            assertEquals(2, tabs.getSelectedIndex());
        });
    }

    @Test
    void stepperClampingKeyNavigationAndBoundsWork() throws Exception {
        assertEquals(1, Stepper.clampValue(-4, 1, 12));
        assertEquals(12, Stepper.clampValue(99, 1, 12));
        assertEquals(5, Stepper.nextValueForKey(4, 1, 12, 1, KeyCode.UP, false));
        assertEquals(9, Stepper.nextValueForKey(4, 1, 12, 1, KeyCode.PAGE_UP, false));
        assertEquals(1, Stepper.nextValueForKey(4, 1, 12, 1, KeyCode.HOME, false));
        assertEquals(12, Stepper.nextValueForKey(4, 1, 12, 1, KeyCode.END, false));
        assertEquals(3, Stepper.nextValueForKey(4, 1, 12, 1, KeyCode.RIGHT, true));

        runOnFx(() -> {
            Stepper stepper = new Stepper(1, 5, 2, 1);
            stepper.increment();
            assertEquals(3, stepper.getValue());
            stepper.setValue(99);
            assertEquals(5, stepper.getValue());
            stepper.increment();
            assertEquals(5, stepper.getValue());
            stepper.setValue(-2);
            assertEquals(1, stepper.getValue());
        });
    }

    @Test
    void smoothScrollTooltipToastAndProgressRingHelpersAreAccurate() throws Exception {
        assertEquals(0.5, SmoothScroll.computeNextVvalue(0.25, -250, 1200, 200), 1e-6);
        assertEquals(0.0, SmoothScroll.computeNextVvalue(0.1, 500, 1200, 200), 1e-6);
        assertEquals(1.0, SmoothScroll.computeNextVvalue(0.9, -500, 1200, 200), 1e-6);

        double cur = 0.0;
        for (int i = 0; i < 60; i++) {
            cur = SmoothScroll.advanceTowardTarget(cur, 1.0, 0.016);
        }
        assertTrue(cur > 0.99);

        assertTrue(ModernTooltip.effectiveShowDelayMs(true) < ModernTooltip.effectiveShowDelayMs(false));
        assertEquals(2, ToastStack.evictExcessCount(4, 3));
        assertEquals(0, ToastStack.evictExcessCount(1, 4));
        assertEquals(-1.0, ProgressRing.clampProgress(-0.4), 1e-6);
        assertEquals(1.0, ProgressRing.clampProgress(1.5), 1e-6);
        assertEquals(-180.0, ProgressRing.determinateSweepAngle(0.5), 1e-6);

        runOnFx(() -> {
            ToastStack stack = new ToastStack(2);
            stack.show("One");
            stack.show("Two");
            stack.show("Three");
            assertEquals(2, stack.getActiveCount());

            ProgressRing ring = new ProgressRing(40);
            ring.setProgress(0.75);
            assertFalse(ring.isIndeterminate());
            assertEquals(0.75, ring.getProgress(), 1e-6);

            StackPane host = new StackPane();
            InAppDialog dlg = InAppDialog.info(host, "Notice", "Body", ModernSlider.AccentTone.BLUE);
            assertTrue(host.getChildren().contains(dlg));
            Motion.setReduceMotion(true);
            dlg.dismiss();
            assertFalse(host.getChildren().contains(dlg));
        });
    }

    @Test
    void allLucideSvgIconsAndLicenseResourceLoadCleanly() throws Exception {
        for (SvgIcons.Icon icon : SvgIcons.Icon.values()) {
            assertNotNull(icon.pathData(), "Missing path for " + icon);
            assertFalse(icon.pathData().isBlank(), "Blank path for " + icon);
            SVGPath svg = SvgIcons.of(icon, 18);
            assertEquals(icon.pathData(), svg.getContent());
            Group group = SvgIcons.sized(icon, 18);
            assertEquals(1, group.getChildren().size());
        }

        try (var stream = SvgIcons.class.getResourceAsStream("/licenses/LUCIDE_LICENSE.txt")) {
            assertNotNull(stream, "LUCIDE_LICENSE.txt missing");
            String text = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
            assertTrue(text.contains("ISC License"));
            assertTrue(text.contains("Lucide Icons and Contributors"));
        }
    }

    @Test
    void controlsGalleryConstructsAndTogglesWithoutError() throws Exception {
        runOnFx(() -> {
            ControlsGalleryOverlay gallery = new ControlsGalleryOverlay(null);
            assertFalse(gallery.isVisible());
            gallery.open();
            assertTrue(gallery.isVisible());
            gallery.close();
            assertFalse(gallery.isVisible());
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
