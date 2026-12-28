package com.daypulse.ui;

import java.util.Arrays;

/**
 * Zero-allocation circular buffer tracker recording frame intervals in nanoseconds and computing
 * rolling FPS, average frame time, 99th-percentile frame time, and worst frame time snapshots.
 */
public final class PerfTracker {

    public record PerfSnapshot(
            int sampleCount,
            double rollingFps,
            double avgMs,
            double p99Ms,
            double worstMs,
            int framesOver20Ms,
            int framesOver50Ms) {

        public static PerfSnapshot empty() {
            return new PerfSnapshot(0, 0.0, 0.0, 0.0, 0.0, 0, 0);
        }
    }

    public static final int DEFAULT_WINDOW_FRAMES = 360;

    private final long[] ringNanos;
    private final long[] sortScratch;
    private int writeCursor = 0;
    private int count = 0;

    private long totalSessionFrames = 0L;
    private double sessionSumMs = 0.0;
    private double sessionWorstMs = 0.0;
    private int sessionOver20Ms = 0;
    private int sessionOver50Ms = 0;

    public PerfTracker() {
        this(DEFAULT_WINDOW_FRAMES);
    }

    public PerfTracker(int windowSize) {
        int cap = Math.max(16, windowSize);
        this.ringNanos = new long[cap];
        this.sortScratch = new long[cap];
    }

    /**
     * Records one frame interval in nanoseconds without performing any heap allocations.
     */
    public synchronized void recordFrameNanos(long dtNanos) {
        if (dtNanos <= 0L) {
            return;
        }
        ringNanos[writeCursor] = dtNanos;
        writeCursor = (writeCursor + 1) % ringNanos.length;
        if (count < ringNanos.length) {
            count++;
        }

        double ms = dtNanos / 1_000_000.0;
        totalSessionFrames++;
        sessionSumMs += ms;
        if (ms > sessionWorstMs) {
            sessionWorstMs = ms;
        }
        if (ms > 20.0) {
            sessionOver20Ms++;
        }
        if (ms > 50.0) {
            sessionOver50Ms++;
        }
    }

    /**
     * Resets both rolling window and session accumulators cleanly (e.g., before an Autopilot benchmark).
     */
    public synchronized void reset() {
        Arrays.fill(ringNanos, 0L);
        writeCursor = 0;
        count = 0;
        totalSessionFrames = 0L;
        sessionSumMs = 0.0;
        sessionWorstMs = 0.0;
        sessionOver20Ms = 0;
        sessionOver50Ms = 0;
    }

    /**
     * Computes a rolling snapshot over the circular buffer (intended to be called ~4x/sec by HUD).
     */
    public synchronized PerfSnapshot rollingSnapshot() {
        if (count == 0) {
            return PerfSnapshot.empty();
        }
        long sumNanos = 0L;
        long worstNanos = 0L;
        int over20 = 0;
        int over50 = 0;

        for (int i = 0; i < count; i++) {
            long dt = ringNanos[i];
            sortScratch[i] = dt;
            sumNanos += dt;
            if (dt > worstNanos) {
                worstNanos = dt;
            }
            if (dt > 20_000_000L) {
                over20++;
            }
            if (dt > 50_000_000L) {
                over50++;
            }
        }
        Arrays.sort(sortScratch, 0, count);
        int p99Index = Math.min(count - 1, Math.max(0, (int) Math.ceil(count * 0.99) - 1));

        double avgMs = (sumNanos / (double) count) / 1_000_000.0;
        double fps = avgMs > 0.01 ? 1000.0 / avgMs : 0.0;
        double p99Ms = sortScratch[p99Index] / 1_000_000.0;
        double worstMs = worstNanos / 1_000_000.0;
        return new PerfSnapshot(count, fps, avgMs, p99Ms, worstMs, over20, over50);
    }

    /**
     * Records a full unbounded percentile snapshot across an array of session intervals (for Autopilot summary).
     */
    public synchronized PerfSnapshot computeSessionSummary(long[] allIntervals, int length) {
        if (length <= 0 || allIntervals == null) {
            return PerfSnapshot.empty();
        }
        long[] copy = Arrays.copyOf(allIntervals, length);
        Arrays.sort(copy);
        long sumNanos = 0L;
        int over20 = 0;
        int over50 = 0;
        for (long dt : copy) {
            sumNanos += dt;
            if (dt > 20_000_000L) over20++;
            if (dt > 50_000_000L) over50++;
        }
        int p99Idx = Math.min(copy.length - 1, Math.max(0, (int) Math.ceil(copy.length * 0.99) - 1));
        double avgMs = (sumNanos / (double) copy.length) / 1_000_000.0;
        double fps = avgMs > 0.01 ? 1000.0 / avgMs : 0.0;
        return new PerfSnapshot(
                copy.length,
                fps,
                avgMs,
                copy[p99Idx] / 1_000_000.0,
                copy[copy.length - 1] / 1_000_000.0,
                over20,
                over50);
    }

    public synchronized long getTotalSessionFrames() {
        return totalSessionFrames;
    }

    public synchronized double getSessionAverageMs() {
        return totalSessionFrames == 0 ? 0.0 : sessionSumMs / totalSessionFrames;
    }

    public synchronized double getSessionWorstMs() {
        return sessionWorstMs;
    }

    public synchronized int getSessionOver20Ms() {
        return sessionOver20Ms;
    }

    public synchronized int getSessionOver50Ms() {
        return sessionOver50Ms;
    }
}
