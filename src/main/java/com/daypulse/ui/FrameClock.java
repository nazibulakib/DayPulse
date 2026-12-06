package com.daypulse.ui;

import javafx.animation.AnimationTimer;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * Single shared {@link AnimationTimer} pulse clock driving all custom canvas renderers,
 * countdown loops, RSVP timing, and performance telemetry. Renderers register only while visible
 * or actively animating, and the clock automatically stops when zero listeners remain.
 */
public final class FrameClock {

    @FunctionalInterface
    public interface FrameListener {
        /**
         * Receives one pulse update with delta time clamped strictly to {@code [0, 0.050]} seconds.
         */
        void onFrame(double dtSeconds, long nowNanos);
    }

    public static final double MAX_DT_SECONDS = 0.050;
    public static final double DEFAULT_FIRST_DT_SECONDS = 0.016;

    private static final FrameClock INSTANCE = new FrameClock();

    private final Set<FrameListener> activeListeners = new LinkedHashSet<>();
    private final List<FrameListener> iterationScratch = new ArrayList<>();
    private final PerfTracker perfTracker = new PerfTracker();

    private AnimationTimer timer;
    private long lastFrameNanos = 0L;
    private boolean timerRunning = false;

    private FrameClock() {
    }

    public static FrameClock getInstance() {
        return INSTANCE;
    }

    /**
     * Registers a visible renderer/loop to receive clamped delta-time ticks on every FX pulse.
     */
    public synchronized void register(FrameListener listener) {
        Objects.requireNonNull(listener, "listener");
        if (activeListeners.add(listener)) {
            syncTimerState();
        }
    }

    /**
     * Unregisters a renderer/loop cleanly when hidden, paused, or settled.
     */
    public synchronized void unregister(FrameListener listener) {
        if (listener == null) {
            return;
        }
        if (activeListeners.remove(listener)) {
            syncTimerState();
        }
    }

    public synchronized int getRegisteredCount() {
        return activeListeners.size();
    }

    public synchronized boolean isRunning() {
        return timerRunning;
    }

    public PerfTracker getPerfTracker() {
        return perfTracker;
    }

    /**
     * Clamps elapsed frame delta strictly to {@code [0, 0.050]} seconds so GC pauses,
     * sleep/wake, or breakpoint pauses never explode physics or timelines.
     */
    public static double computeClampedDt(long prevNanos, long nowNanos) {
        if (prevNanos <= 0L) {
            return DEFAULT_FIRST_DT_SECONDS;
        }
        long diff = Math.max(0L, nowNanos - prevNanos);
        return Math.min(MAX_DT_SECONDS, diff / 1_000_000_000.0);
    }

    /**
     * Package/test helper driving one deterministic frame pulse without instantiating an FX toolkit.
     */
    synchronized void dispatchPulseForTest(long nowNanos) {
        handleTick(nowNanos);
    }

    private synchronized void syncTimerState() {
        boolean shouldRun = !activeListeners.isEmpty();
        if (shouldRun && !timerRunning) {
            ensureTimerCreated();
            lastFrameNanos = 0L;
            timerRunning = true;
            timer.start();
        } else if (!shouldRun && timerRunning) {
            timerRunning = false;
            lastFrameNanos = 0L;
            if (timer != null) {
                timer.stop();
            }
        }
    }

    private void ensureTimerCreated() {
        if (timer != null) {
            return;
        }
        timer = new AnimationTimer() {
            @Override
            public void handle(long now) {
                handleTick(now);
            }
        };
    }

    private void handleTick(long nowNanos) {
        long prev;
        double dt;
        synchronized (this) {
            prev = lastFrameNanos;
            dt = computeClampedDt(prev, nowNanos);
            lastFrameNanos = nowNanos;
            iterationScratch.clear();
            iterationScratch.addAll(activeListeners);
        }
        if (prev > 0L) {
            perfTracker.recordFrameNanos(nowNanos - prev);
        }
        for (int i = 0; i < iterationScratch.size(); i++) {
            FrameListener listener = iterationScratch.get(i);
            boolean stillRegistered;
            synchronized (this) {
                stillRegistered = activeListeners.contains(listener);
            }
            if (stillRegistered) {
                listener.onFrame(dt, nowNanos);
            }
        }
    }
}
