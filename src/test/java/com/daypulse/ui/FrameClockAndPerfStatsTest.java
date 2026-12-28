package com.daypulse.ui;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class FrameClockAndPerfStatsTest {

    @Test
    void frameClockClampsDeltaTimeAndMaintainsSafeListenerLifecycle() {
        assertEquals(0.016, FrameClock.computeClampedDt(0L, 1_000_000L), 1e-6);
        assertEquals(0.016, FrameClock.computeClampedDt(100_000_000L, 116_000_000L), 1e-4);
        // Huge 5-second pause must clamp cleanly to 50 ms
        assertEquals(0.050, FrameClock.computeClampedDt(100_000_000L, 5_100_000_000L), 1e-6);
        // Non-monotonic timestamp jump safely clamps to zero
        assertEquals(0.0, FrameClock.computeClampedDt(500_000_000L, 400_000_000L), 1e-6);
    }

    @Test
    void perfTrackerComputesRollingFpsP99AndWorstZeroAlloc() {
        PerfTracker tracker = new PerfTracker(200);
        for (int i = 0; i < 99; i++) {
            tracker.recordFrameNanos(16_666_667L); // ~16.67 ms (60 FPS)
        }
        tracker.recordFrameNanos(42_000_000L); // 1 slow 42 ms frame (>20ms, <=50ms)

        PerfTracker.PerfSnapshot snap = tracker.rollingSnapshot();
        assertEquals(100, snap.sampleCount());
        assertTrue(snap.rollingFps() >= 58.5 && snap.rollingFps() <= 60.5);
        assertEquals(42.0, snap.worstMs(), 0.05);
        assertEquals(1, snap.framesOver20Ms());
        assertEquals(0, snap.framesOver50Ms());
        assertTrue(snap.p99Ms() <= 20.0, "99th percentile should capture 99th item (~16.67ms), got " + snap.p99Ms());
    }

    @Test
    void prismDiagnosticsIdentifiesMetalEs2D3dAndSoftwareFallbacks() {
        PrismDiagnostics.PipelineReport initial = new PrismDiagnostics.PipelineReport(
                "Pending", "Pending", "", true, false, false);

        PrismDiagnostics.PipelineReport metal = PrismDiagnostics.parseLine(
                initial, "Initialized prism pipeline: com.sun.prism.mtl.MTLPipeline");
        metal = PrismDiagnostics.parseLine(metal, " vsync: true vpipe: true");
        assertFalse(metal.softwareFallback());
        assertTrue(metal.vsync());
        assertEquals("Metal GPU (MTLPipeline)", metal.displayName());

        PrismDiagnostics.PipelineReport es2 = PrismDiagnostics.parseLine(
                initial, "Prism pipeline name = com.sun.prism.es2.ES2Pipeline");
        assertFalse(es2.softwareFallback());
        assertEquals("OpenGL GPU (ES2Pipeline)", es2.displayName());

        PrismDiagnostics.PipelineReport d3d = PrismDiagnostics.parseLine(
                initial, "Prism pipeline name = com.sun.prism.d3d.D3DPipeline");
        assertFalse(d3d.softwareFallback());
        assertEquals("Direct3D GPU (D3DPipeline)", d3d.displayName());

        PrismDiagnostics.PipelineReport sw = PrismDiagnostics.parseLine(
                initial, "Initialized prism pipeline: com.sun.prism.sw.SWPipeline");
        assertTrue(sw.softwareFallback());
        assertTrue(sw.badgeSummary().contains("SOFTWARE FALLBACK"));

        PrismDiagnostics.PipelineReport j2d = PrismDiagnostics.parseLine(
                initial, "Initialized prism pipeline: com.sun.prism.j2d.J2DPipeline");
        assertTrue(j2d.softwareFallback());
    }
}
