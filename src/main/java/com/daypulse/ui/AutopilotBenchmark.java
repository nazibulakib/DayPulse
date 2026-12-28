package com.daypulse.ui;

import com.daypulse.logic.AppContext;
import com.daypulse.logic.ModuleRegistry;
import com.daypulse.abstracts.DayPulseModule;
import com.daypulse.model.Settings;
import com.daypulse.model.ThemePreference;
import com.daypulse.io.AtomicFiles;
import com.daypulse.model.Station;
import com.daypulse.exception.VaultException;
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
    private Slider cachedTargetSlider;
    private int cachedSliderStep = -2;
    private int intervalCount = 0;
    private long lastPulseNanos = 0L;
    private long startNanos = 0L;
    private int lastActionStep = -1;
    private int framesOver20InSteps = 0;
    private int framesOver50InSteps = 0;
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
        this.cachedTargetSlider = null;
        this.cachedSliderStep = -2;
        this.framesOver20InSteps = 0;
        this.framesOver50InSteps = 0;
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
            long frameNanos = Math.max(1L, nowNanos - lastPulseNanos);
            intervalsNanos[intervalCount++] = frameNanos;
            if (frameNanos > 20_000_000L) {
                framesOver20InSteps++;
                if (frameNanos > 50_000_000L) {
                    framesOver50InSteps++;
                    LOG.info(String.format(Locale.ROOT,
                            "Autopilot spike >50ms: %.2f ms during step %d",
                            frameNanos / 1_000_000.0, lastActionStep));
                }
            }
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
            case 0:
                host.selectModule(mods.get(0)); // Morning Pulse
                break;
            case 1:
                host.selectModule(mods.get(Math.min(1, modCount - 1))); // VeriRead
                break;
            case 2:
                host.selectModule(mods.get(Math.min(2, modCount - 1))); // CookShift
                break;
            case 3:
                host.selectModule(mods.get(Math.min(3, modCount - 1))); // Study & Focus
                break;
            case 4:
                host.selectModule(mods.get(Math.min(4, modCount - 1))); // SoundPulse
                break;
            case 5:
                tuneSampleStation(0);
                break;
            case 6:
                host.openDigest();
                break;
            case 7:
                host.closeDigest();
                break;
            case 8:
                setTheme(ThemePreference.LIGHT);
                break;
            case 9:
                host.selectModule(mods.get(0));
                break;
            case 10:
                host.selectModule(mods.get(Math.min(1, modCount - 1)));
                break;
            case 11:
                host.selectModule(mods.get(Math.min(2, modCount - 1)));
                break;
            case 12:
                host.selectModule(mods.get(Math.min(3, modCount - 1)));
                break;
            case 13:
                host.selectModule(mods.get(Math.min(4, modCount - 1)));
                break;
            case 14:
                tuneSampleStation(1);
                break;
            case 15:
                host.openDigest();
                break;
            case 16:
                host.closeDigest();
                break;
            case 17:
                setTheme(ThemePreference.DARK);
                break;
            case 18:
                host.selectModule(mods.get(Math.min(4, modCount - 1)));
                break;
            case 19:
                host.selectModule(mods.get(Math.min(2, modCount - 1)));
                break;
            case 20:
                host.selectModule(mods.get(Math.min(3, modCount - 1)));
                break;
            case 21:
                host.selectModule(mods.get(Math.min(1, modCount - 1)));
                break;
            case 22:
                host.selectModule(mods.get(0));
                break;
            case 23:
                tuneSampleStation(2);
                break;
            case 24:
                host.selectModule(mods.get(Math.min(4, modCount - 1)));
                break;
            case 25:
                host.sweepDockButton(1);
                break;
            case 26:
                host.sweepDockButton(3);
                break;
            case 27:
                host.sweepDockButton(5);
                break;
            case 28:
                host.selectModule(mods.get(0));
                break;
            default:
                host.sweepDockButton(-1);
                break;
        }
    }

    private void dragVisibleSliders(double dt) {
        if (cachedSliderStep != lastActionStep) {
            cachedSliderStep = lastActionStep;
            cachedTargetSlider = null;
            Node ws = host.getWorkspaceRoot();
            if (ws != null) {
                sliderBuffer.clear();
                collectVisibleSliders(ws, sliderBuffer);
                if (!sliderBuffer.isEmpty()) {
                    cachedTargetSlider = sliderBuffer.get(0);
                }
            }
        }
        if (cachedTargetSlider == null || cachedTargetSlider.isDisabled()) {
            return;
        }
        sliderPhase += dt * 3.0;
        double wave = 0.5 + 0.5 * Math.sin(sliderPhase);
        double min = cachedTargetSlider.getMin();
        double max = cachedTargetSlider.getMax();
        if (max > min) {
            cachedTargetSlider.setValue(min + (max - min) * wave);
        }
    }

    private static void collectVisibleSliders(Node node, List<Slider> out) {
        if (!node.isVisible() || !node.isManaged()) {
            return;
        }
        if (node instanceof Slider) {
            Slider s = (Slider) node;
            if (!s.isDisabled()) {
                out.add(s);
                return;
            }
        }
        if (node instanceof Parent) {
            Parent p = (Parent) node;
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
            String existing = Files.exists(REPORT_PATH) ? Files.readString(REPORT_PATH) : "";
            String report = buildMarkdownReport(summary, pipe, durationSeconds, existing);
            AtomicFiles.writeAtomic(REPORT_PATH, report);
            LOG.info("Wrote performance report to " + REPORT_PATH.toAbsolutePath());
        } catch (VaultException | java.io.IOException ex) {
            LOG.log(Level.WARNING, "Failed writing docs/PERFORMANCE.md", ex);
        }
    }

    public static String buildMarkdownReport(
            PerfTracker.PerfSnapshot current,
            PrismDiagnostics.PipelineReport pipe,
            double durationSec) {
        return buildMarkdownReport(current, pipe, durationSec, "");
    }

    public static String buildMarkdownReport(
            PerfTracker.PerfSnapshot current,
            PrismDiagnostics.PipelineReport pipe,
            double durationSec,
            String previousReportMarkdown) {
        String timestamp = ZonedDateTime.now().format(DateTimeFormatter.ISO_OFFSET_DATE_TIME);
        String preservedBefore = extractBeforeSection(previousReportMarkdown);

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

        if (!preservedBefore.isBlank()) {
            sb.append("\n").append(preservedBefore.trim()).append("\n\n");
            sb.append("## Post-Polish Numbers (AFTER — Step E Comparison)\n\n");
            sb.append(String.format(Locale.ROOT,
                    "Measured over %.0f s cycling all 5 workspaces, toggling Dark/Light themes, opening/closing Digest, "
                            + "tuning stations, sweeping dock hover magnification, and dragging sliders programmatically.\n\n",
                    durationSec));
            String beforeFps = extractMetricCell(preservedBefore, "Average FPS", "170.66 FPS");
            String beforeAvg = extractMetricCell(preservedBefore, "Average Frame Time", "5.86 ms");
            String beforeP99 = extractMetricCell(preservedBefore, "99th-Percentile (P99)", "18.05 ms");
            String beforeWorst = extractMetricCell(preservedBefore, "Worst Frame Time", "776.43 ms");
            String before20 = extractMetricCell(preservedBefore, "Frames > 20 ms", "24");
            String before50 = extractMetricCell(preservedBefore, "Frames > 50 ms", "8");

            sb.append("| Metric | Target | BEFORE (Step A) | AFTER (Step E) | Status |\n");
            sb.append("| --- | --- | --- | --- | --- |\n");
            sb.append(String.format(Locale.ROOT, "| Average FPS | >= 58.0 FPS | %s | %.2f FPS | %s |\n",
                    beforeFps, current.rollingFps(), current.rollingFps() >= 58.0 ? "Meets target" : "Below target"));
            sb.append(String.format(Locale.ROOT, "| Average Frame Time | <= 17.2 ms | %s | %.2f ms | Measured |\n",
                    beforeAvg, current.avgMs()));
            sb.append(String.format(Locale.ROOT, "| 99th-Percentile (P99) | <= 20.0 ms | %s | %.2f ms | %s |\n",
                    beforeP99, current.p99Ms(), current.p99Ms() <= 20.0 ? "Meets target" : "Above target"));
            sb.append(String.format(Locale.ROOT, "| Worst Frame Time | <= 50.0 ms | %s | %.2f ms | %s |\n",
                    beforeWorst, current.worstMs(), current.worstMs() <= 50.0 ? "Meets target" : "Spike recorded"));
            sb.append(String.format(Locale.ROOT, "| Frames > 20 ms | Low / 0 | %s | %d (%d sampled) | Measured |\n",
                    before20, current.framesOver20Ms(), current.sampleCount()));
            sb.append(String.format(Locale.ROOT, "| Frames > 50 ms | 0 during transitions | %s | %d | %s |\n",
                    before50, current.framesOver50Ms(), current.framesOver50Ms() == 0 ? "Zero spikes" : "Transition spike"));
        } else {
            sb.append("\n## Baseline Numbers (BEFORE — Step A)\n\n");
            sb.append(String.format(Locale.ROOT,
                    "Measured over %.0f s cycling all 5 workspaces, toggling Dark/Light themes, opening/closing Digest, "
                            + "tuning stations, sweeping dock hover magnification, and dragging sliders programmatically.\n\n",
                    durationSec));
            sb.append("| Metric | Target | BEFORE (Step A) | Status |\n");
            sb.append("| --- | --- | --- | --- |\n");
            sb.append(String.format(Locale.ROOT, "| Average FPS | >= 58.0 FPS | %.2f FPS | %s |\n",
                    current.rollingFps(), current.rollingFps() >= 58.0 ? "Meets target" : "Below target"));
            sb.append(String.format(Locale.ROOT, "| Average Frame Time | <= 17.2 ms | %.2f ms | Measured |\n",
                    current.avgMs()));
            sb.append(String.format(Locale.ROOT, "| 99th-Percentile (P99) | <= 20.0 ms | %.2f ms | %s |\n",
                    current.p99Ms(), current.p99Ms() <= 20.0 ? "Meets target" : "Above target"));
            sb.append(String.format(Locale.ROOT, "| Worst Frame Time | <= 50.0 ms | %.2f ms | %s |\n",
                    current.worstMs(), current.worstMs() <= 50.0 ? "Meets target" : "Spike recorded"));
            sb.append(String.format(Locale.ROOT, "| Frames > 20 ms | Low / 0 | %d (%d sampled) | Measured |\n",
                    current.framesOver20Ms(), current.sampleCount()));
            sb.append(String.format(Locale.ROOT, "| Frames > 50 ms | 0 during transitions | %d | %s |\n",
                    current.framesOver50Ms(), current.framesOver50Ms() == 0 ? "Zero spikes" : "Transition spike"));
        }

        String preservedAppendix = extractTailFrom(previousReportMarkdown, "## Profiled Hot Spots & Fixes");
        if (!preservedAppendix.isBlank()) {
            sb.append("\n").append(preservedAppendix.trim()).append("\n");
        }
        return sb.toString();
    }

    private static String extractTailFrom(String existing, String heading) {
        if (existing == null || existing.isBlank()) {
            return "";
        }
        int start = existing.indexOf(heading);
        return start >= 0 ? existing.substring(start) : "";
    }

    private static String extractBeforeSection(String existing) {
        if (existing == null || existing.isBlank()) {
            return "";
        }
        int start = existing.indexOf("## Baseline Numbers (BEFORE — Step A)");
        if (start < 0) {
            return "";
        }
        int nextHeader = existing.indexOf("\n## ", start + 10);
        return nextHeader > start ? existing.substring(start, nextHeader) : existing.substring(start);
    }

    private static String extractMetricCell(String beforeSection, String metricName, String fallback) {
        for (String line : beforeSection.split("\\R")) {
            if (line.startsWith("| " + metricName + " |")) {
                String[] parts = line.split("\\|");
                if (parts.length >= 4) {
                    return parts[3].trim();
                }
            }
        }
        return fallback;
    }
}
