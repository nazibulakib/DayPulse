package com.daypulse.ui;

import com.daypulse.app.AppContext;
import com.daypulse.app.ModuleRegistry;
import com.daypulse.core.DayPulseModule;
import com.daypulse.core.Settings;
import com.daypulse.core.ThemePreference;
import com.daypulse.data.AtomicFiles;
import com.daypulse.sound.Station;
import com.daypulse.util.VaultException;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.control.Slider;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Dev-only 60-second automated autopilot benchmark driving workspace transitions,
 * Digest drawer open/close, Dark/Light theme changes, SoundPulse radio tuning,
 * slider dragging, and dock magnification while sampling exact live {@link FrameClock}
 * frame deltas and recording metrics into {@code docs/PERFORMANCE.md}.
 */
public final class AutopilotBenchmark {

    public interface HostCallbacks {
        void selectModule(DayPulseModule module);

        void openDigest();

        void closeDigest();

        void sweepDockButton(int index);

        Node getWorkspaceRoot();

        void ensurePerfHudOpen();

        void notifyStatus(String message);
    }

    private static final Logger LOG = Logger.getLogger(AutopilotBenchmark.class.getName());
    public static final double DEFAULT_DURATION_SECONDS = 60.0;
    private static final int MAX_SAMPLE_CAPACITY = 16_384;
    private static final Path REPORT_PATH = Path.of("docs/PERFORMANCE.md");

    private final AppContext context;
    private final ModuleRegistry registry;
    private final HostCallbacks host;
    private final double durationSeconds;

    private final long[] intervalsNanos = new long[MAX_SAMPLE_CAPACITY];
    private final List<Slider> sliderBuffer = new ArrayList<>(12);
    private int intervalCount = 0;
    private long lastPulseNanos = 0L;
    private long startNanos = 0L;
    private int lastActionStep = -1;
    private double sliderPhase = 0.0;
    private boolean running = false;
    private Settings savedSettings;
    private Consumer<PerfTracker.PerfSnapshot> onFinished;
    private FrameClock.FrameListener benchmarkListener;

    public AutopilotBenchmark(AppContext context, ModuleRegistry registry, HostCallbacks host) {
        this(context, registry, host, DEFAULT_DURATION_SECONDS);
    }

    public AutopilotBenchmark(
            AppContext context,
            ModuleRegistry registry,
            HostCallbacks host,
            double durationSeconds) {
        this.context = context;
        this.registry = registry;
        this.host = host;
        this.durationSeconds = Math.max(5.0, durationSeconds);
    }

    public boolean isRunning() {
        return running;
    }

    public void start(Consumer<PerfTracker.PerfSnapshot> completionCallback) {
        if (running) {
            return;
        }
        this.onFinished = completionCallback;
        this.running = true;
        this.intervalCount = 0;
        this.lastPulseNanos = 0L;
        this.startNanos = System.nanoTime();
        this.lastActionStep = -1;
        this.sliderPhase = 0.0;

        this.savedSettings = context.getSettings();
        if (savedSettings.reduceMotion() || !savedSettings.onboardingCompleted()
                || savedSettings.themePreference() != ThemePreference.DARK) {
            context.updateSettings(savedSettings
                    .withReduceMotion(false)
                    .withOnboardingCompleted(true)
                    .withThemePreference(ThemePreference.DARK));
        }

        FrameClock.getInstance().getPerfTracker().reset();
        host.ensurePerfHudOpen();
        host.notifyStatus("Autopilot 60s benchmark started...");

        benchmarkListener = (dt, nowNanos) -> onPulse(dt, nowNanos);
        FrameClock.getInstance().register(benchmarkListener);
    }

    public void cancel() {
        if (!running) {
            return;
        }
        running = false;
        FrameClock.getInstance().unregister(benchmarkListener);
        restoreStateQuietly();
    }

    private void onPulse(double dt, long nowNanos) {
        if (!running) {
            return;
        }
        if (lastPulseNanos > 0L && intervalCount < MAX_SAMPLE_CAPACITY) {
            intervalsNanos[intervalCount++] = Math.max(1L, nowNanos - lastPulseNanos);
        }
        lastPulseNanos = nowNanos;

        double elapsed = (System.nanoTime() - startNanos) / 1_000_000_000.0;
        if (elapsed >= durationSeconds) {
            finish();
            return;
        }

        int step = (int) Math.floor(elapsed / 2.0);
        if (step != lastActionStep) {
            lastActionStep = step;
            runScriptedAction(step);
        }
        dragVisibleSliders(dt);
    }

    private void runScriptedAction(int step) {
        List<DayPulseModule> mods = registry.getModules();
        int modCount = mods.size();
        if (modCount == 0) {
            return;
        }

        switch (step) {
            case 0 -> host.selectModule(mods.get(0)); // Morning Pulse
            case 1 -> host.selectModule(mods.get(Math.min(1, modCount - 1))); // VeriRead
            case 2 -> host.selectModule(mods.get(Math.min(2, modCount - 1))); // CookShift
            case 3 -> host.selectModule(mods.get(Math.min(3, modCount - 1))); // Vitality
            case 4 -> host.selectModule(mods.get(Math.min(4, modCount - 1))); // SoundPulse
            case 5 -> tuneSampleStation(0);
            case 6 -> host.openDigest();
            case 7 -> host.closeDigest();
            case 8 -> setTheme(ThemePreference.LIGHT);
            case 9 -> host.selectModule(mods.get(0));
            case 10 -> host.selectModule(mods.get(Math.min(1, modCount - 1)));
            case 11 -> host.selectModule(mods.get(Math.min(2, modCount - 1)));
            case 12 -> host.selectModule(mods.get(Math.min(3, modCount - 1)));
            case 13 -> host.selectModule(mods.get(Math.min(4, modCount - 1)));
            case 14 -> tuneSampleStation(1);
            case 15 -> host.openDigest();
            case 16 -> host.closeDigest();
            case 17 -> setTheme(ThemePreference.DARK);
            case 18 -> host.selectModule(mods.get(Math.min(4, modCount - 1)));
            case 19 -> host.selectModule(mods.get(Math.min(2, modCount - 1)));
            case 20 -> host.selectModule(mods.get(Math.min(3, modCount - 1)));
            case 21 -> host.selectModule(mods.get(Math.min(1, modCount - 1)));
            case 22 -> host.selectModule(mods.get(0));
            case 23 -> tuneSampleStation(2);
            case 24 -> host.selectModule(mods.get(Math.min(4, modCount - 1)));
            case 25 -> host.sweepDockButton(1);
            case 26 -> host.sweepDockButton(3);
            case 27 -> host.sweepDockButton(5);
            case 28 -> host.selectModule(mods.get(0));
            default -> host.sweepDockButton(-1);
        }
    }

    private void dragVisibleSliders(double dt) {
        Node ws = host.getWorkspaceRoot();
        if (ws == null) {
            return;
        }
        sliderPhase += dt * 3.0;
        double wave = 0.5 + 0.5 * Math.sin(sliderPhase);

        sliderBuffer.clear();
        collectVisibleSliders(ws, sliderBuffer);
        if (sliderBuffer.isEmpty()) {
            return;
        }
        Slider target = sliderBuffer.get(0);
        double min = target.getMin();
        double max = target.getMax();
        if (max > min) {
            target.setValue(min + (max - min) * wave);
        }
    }

    private static void collectVisibleSliders(Node node, List<Slider> out) {
        if (!node.isVisible() || !node.isManaged()) {
            return;
        }
        if (node instanceof Slider s && !s.isDisabled()) {
            out.add(s);
            return;
        }
        if (node instanceof Parent p) {
            for (Node child : p.getChildrenUnmodifiable()) {
                collectVisibleSliders(child, out);
            }
        }
    }

    private void setTheme(ThemePreference pref) {
        Settings cur = context.getSettings();
        if (cur.themePreference() != pref) {
            context.updateSettings(cur.withThemePreference(pref));
        }
    }

    private void tuneSampleStation(int idx) {
        List<Station> curated = context.getCuratedStationSource().getAllBundled();
        if (curated.isEmpty()) {
            return;
        }
        Station s = curated.get(Math.floorMod(idx, curated.size()));
        context.getPlayerEngine().tune(s);
    }

    private void finish() {
        running = false;
        FrameClock.getInstance().unregister(benchmarkListener);

        PerfTracker.PerfSnapshot summary = FrameClock.getInstance()
                .getPerfTracker()
                .computeSessionSummary(intervalsNanos, intervalCount);

        restoreStateQuietly();
        writeBaselineReport(summary);

        String msg = String.format(Locale.ROOT,
                "Autopilot complete: %.1f FPS · Avg %.2f ms · P99 %.2f ms · Worst %.2f ms",
                summary.rollingFps(), summary.avgMs(), summary.p99Ms(), summary.worstMs());
        host.notifyStatus(msg);
        if (onFinished != null) {
            onFinished.accept(summary);
        }
    }

    private void restoreStateQuietly() {
        try {
            host.closeDigest();
            host.sweepDockButton(-1);
            context.getPlayerEngine().stop();
            if (savedSettings != null) {
                context.updateSettings(savedSettings);
            }
        } catch (Exception ex) {
            LOG.log(Level.FINE, "Benchmark cleanup note: " + ex.getMessage(), ex);
        }
    }

    private void writeBaselineReport(PerfTracker.PerfSnapshot summary) {
        try {
            if (REPORT_PATH.getParent() != null) {
                Files.createDirectories(REPORT_PATH.getParent());
            }
            PrismDiagnostics.PipelineReport pipe = PrismDiagnostics.getReport();
            String report = buildMarkdownReport(summary, pipe, durationSeconds);
            AtomicFiles.writeAtomic(REPORT_PATH, report);
            LOG.info("Wrote performance report to " + REPORT_PATH.toAbsolutePath());
        } catch (VaultException | java.io.IOException ex) {
            LOG.log(Level.WARNING, "Failed writing docs/PERFORMANCE.md", ex);
        }
    }

    public static String buildMarkdownReport(
            PerfTracker.PerfSnapshot before,
            PrismDiagnostics.PipelineReport pipe,
            double durationSec) {
        String timestamp = ZonedDateTime.now().format(DateTimeFormatter.ISO_OFFSET_DATE_TIME);
        StringBuilder sb = new StringBuilder();
        sb.append("# DayPulse GUI Performance Report\n\n");
        sb.append("Generated by the built-in 60-second Autopilot Benchmark (`--autopilot` / Dev Panel).\n\n");
        sb.append("## Environment & Rendering Pipeline\n\n");
        sb.append("- **Recorded:** ").append(timestamp).append("\n");
        sb.append("- **OS / Arch:** ").append(System.getProperty("os.name"))
                .append(" ").append(System.getProperty("os.version"))
                .append(" (").append(System.getProperty("os.arch")).append(")\n");
        sb.append("- **JDK:** ").append(System.getProperty("java.version")).append("\n");
        sb.append("- **JavaFX Runtime:** ").append(System.getProperty("javafx.runtime.version", "unknown")).append("\n");
        sb.append("- **Active Prism Pipeline:** `").append(pipe.pipelineClass()).append("` (")
                .append(pipe.displayName()).append(")\n");
        sb.append("- **Init Order:** `").append(pipe.initOrder().isBlank() ? "default" : pipe.initOrder()).append("`\n");
        sb.append("- **VSync Enabled:** ").append(pipe.vsync()).append("\n");
        if (pipe.softwareFallback()) {
            sb.append("- **WARNING — SOFTWARE RENDERING FALLBACK ACTIVE:** CPU rendering is active; "
                    + "expect dropped frames until GPU acceleration (`mtl`, `es2`, or `d3d`) is available.\n");
        } else {
            sb.append("- **Hardware Acceleration:** Active (no software fallback).\n");
        }

        sb.append("\n## Baseline Numbers (BEFORE — Step A)\n\n");
        sb.append(String.format(Locale.ROOT,
                "Measured over %.0f s cycling all 5 workspaces, toggling Dark/Light themes, opening/closing Digest, "
                        + "tuning stations, sweeping dock hover magnification, and dragging sliders programmatically.\n\n",
                durationSec));
        sb.append("| Metric | Target | BEFORE (Step A) | Status |\n");
        sb.append("| --- | --- | --- | --- |\n");
        sb.append(String.format(Locale.ROOT, "| Average FPS | >= 58.0 FPS | %.2f FPS | %s |\n",
                before.rollingFps(), before.rollingFps() >= 58.0 ? "Meets target" : "Below target"));
        sb.append(String.format(Locale.ROOT, "| Average Frame Time | <= 17.2 ms | %.2f ms | Measured |\n",
                before.avgMs()));
        sb.append(String.format(Locale.ROOT, "| 99th-Percentile (P99) | <= 20.0 ms | %.2f ms | %s |\n",
                before.p99Ms(), before.p99Ms() <= 20.0 ? "Meets target" : "Above target"));
        sb.append(String.format(Locale.ROOT, "| Worst Frame Time | <= 50.0 ms | %.2f ms | %s |\n",
                before.worstMs(), before.worstMs() <= 50.0 ? "Meets target" : "Spike recorded"));
        sb.append(String.format(Locale.ROOT, "| Frames > 20 ms | Low / 0 | %d (%d sampled) | Measured |\n",
                before.framesOver20Ms(), before.sampleCount()));
        sb.append(String.format(Locale.ROOT, "| Frames > 50 ms | 0 during transitions | %d | %s |\n",
                before.framesOver50Ms(), before.framesOver50Ms() == 0 ? "Zero spikes" : "Transition spike"));

        sb.append("\n## Post-Polish Numbers (AFTER — Step E)\n\n");
        sb.append("_Pending Steps B–E completion and final Step E Autopilot re-run._\n");
        return sb.toString();
    }
}
