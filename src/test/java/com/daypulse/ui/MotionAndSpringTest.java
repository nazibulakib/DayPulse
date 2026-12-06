package com.daypulse.ui;

import javafx.util.Duration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class MotionAndSpringTest {

    @AfterEach
    void restoreMotionFlag() {
        Motion.setReduceMotion(false);
    }

    @Test
    void durationTokensAndSplinesMatchContract() {
        assertEquals(90.0, Motion.INSTANT.toMillis());
        assertEquals(150.0, Motion.FAST.toMillis());
        assertEquals(250.0, Motion.BASE.toMillis());
        assertEquals(500.0, Motion.SLOW.toMillis());
        assertEquals(10, Motion.MAX_STAGGER_ITEMS);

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
}
