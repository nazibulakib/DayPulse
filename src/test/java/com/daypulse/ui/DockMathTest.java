package com.daypulse.ui;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class DockMathTest {

    @Test
    void magnificationPeaksAtHoveredIndexWithNeighborFalloff() {
        assertEquals(1.25, FloatingDock.computeTargetScale(2, 2, false), 1e-6);
        assertEquals(1.12, FloatingDock.computeTargetScale(1, 2, false), 1e-6);
        assertEquals(1.12, FloatingDock.computeTargetScale(3, 2, false), 1e-6);
        assertEquals(1.04, FloatingDock.computeTargetScale(0, 2, false), 1e-6);
        assertEquals(1.04, FloatingDock.computeTargetScale(4, 2, false), 1e-6);
        assertEquals(1.00, FloatingDock.computeTargetScale(5, 2, false), 1e-6);
    }

    @Test
    void reduceMotionOrNoHoverKeepsUniformScale() {
        assertEquals(1.00, FloatingDock.computeTargetScale(2, 2, true), 1e-6);
        assertEquals(1.00, FloatingDock.computeTargetScale(1, 2, true), 1e-6);
        assertEquals(1.00, FloatingDock.computeTargetScale(0, -1, false), 1e-6);
    }
}
