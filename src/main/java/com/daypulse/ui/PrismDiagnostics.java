package com.daypulse.ui;

import java.io.ByteArrayOutputStream;
import java.io.OutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Captures and parses JavaFX Prism pipeline startup output so the active renderer
 * (e.g., Metal, OpenGL ES2, Direct3D, or software fallback) can be surfaced at launch,
 * in the Dev Performance HUD, and in benchmark reports.
 */
public final class PrismDiagnostics {

    private static final Logger LOG = Logger.getLogger(PrismDiagnostics.class.getName());

    public record PipelineReport(
            String pipelineClass,
            String displayName,
            String initOrder,
            boolean vsync,
            boolean softwareFallback,
            boolean telemetryCaptured) {

        public String badgeSummary() {
            if (softwareFallback) {
                return "SOFTWARE FALLBACK (" + displayName + ")";
            }
            return displayName + (vsync ? " · vsync" : "");
        }
    }

    private static volatile boolean captureInstalled = false;
    private static volatile boolean userVerboseRequested = false;
    private static volatile PipelineReport latestReport = new PipelineReport(
            "Initializing...",
            "Pending",
            "",
            true,
            false,
            false);

    private PrismDiagnostics() {
    }

    /**
     * Installs startup capture before JavaFX initializes Prism.
     * Enables {@code prism.verbose=true} automatically during launch unless the caller
     * explicitly configured it, while forwarding verbose shader traces only when requested.
     */
    public static synchronized void installStartupCapture() {
        if (captureInstalled) {
            return;
        }
        captureInstalled = true;

        String explicitVerbose = System.getProperty("prism.verbose");
        userVerboseRequested = "true".equalsIgnoreCase(explicitVerbose);
        if (explicitVerbose == null) {
            System.setProperty("prism.verbose", "true");
        }

        PrintStream origOut = System.out;
        PrintStream origErr = System.err;
        System.setOut(new PrintStream(new LineMonitorStream(origOut, false), true, StandardCharsets.UTF_8));
        System.setErr(new PrintStream(new LineMonitorStream(origErr, true), true, StandardCharsets.UTF_8));
    }

    public static PipelineReport getReport() {
        return latestReport;
    }

    /**
     * Pure line parser extracted for deterministic unit testing across Metal, ES2, D3D, SW, and J2D outputs.
     */
    public static PipelineReport parseLine(PipelineReport current, String line) {
        if (line == null || line.isBlank()) {
            return current;
        }
        String trimmed = line.trim();
        String pipelineClass = current.pipelineClass();
        String displayName = current.displayName();
        String initOrder = current.initOrder();
        boolean vsync = current.vsync();
        boolean captured = current.telemetryCaptured();

        if (trimmed.startsWith("Prism pipeline init order:")) {
            initOrder = trimmed.substring("Prism pipeline init order:".length()).trim();
            captured = true;
        } else if (trimmed.startsWith("Prism pipeline name =")) {
            pipelineClass = trimmed.substring("Prism pipeline name =".length()).trim();
            displayName = formatPipelineDisplay(pipelineClass);
            captured = true;
        } else if (trimmed.startsWith("Initialized prism pipeline:")) {
            pipelineClass = trimmed.substring("Initialized prism pipeline:".length()).trim();
            displayName = formatPipelineDisplay(pipelineClass);
            captured = true;
        } else if (trimmed.contains("vsync:")) {
            vsync = trimmed.contains("vsync: true");
            captured = true;
        }

        boolean sw = isSoftwarePipelineName(pipelineClass);
        return new PipelineReport(pipelineClass, displayName, initOrder, vsync, sw, captured);
    }

    public static boolean isSoftwarePipelineName(String pipelineClass) {
        if (pipelineClass == null || pipelineClass.isBlank()) {
            return false;
        }
        String lower = pipelineClass.toLowerCase(Locale.ROOT);
        return lower.contains("swpipeline")
                || lower.contains("j2dpipeline")
                || lower.endsWith(".sw")
                || lower.contains("software");
    }

    public static String formatPipelineDisplay(String pipelineClass) {
        if (pipelineClass == null || pipelineClass.isBlank()) {
            return "Unknown";
        }
        String simple = pipelineClass.contains(".")
                ? pipelineClass.substring(pipelineClass.lastIndexOf('.') + 1)
                : pipelineClass;
        if (simple.equalsIgnoreCase("MTLPipeline")) {
            return "Metal GPU (MTLPipeline)";
        }
        if (simple.equalsIgnoreCase("ES2Pipeline")) {
            return "OpenGL GPU (ES2Pipeline)";
        }
        if (simple.equalsIgnoreCase("D3DPipeline")) {
            return "Direct3D GPU (D3DPipeline)";
        }
        if (simple.equalsIgnoreCase("SWPipeline")) {
            return "CPU Software (SWPipeline)";
        }
        if (simple.equalsIgnoreCase("J2DPipeline")) {
            return "Java2D Software (J2DPipeline)";
        }
        return simple;
    }

    private static synchronized void onOutputLine(String line) {
        PipelineReport prev = latestReport;
        PipelineReport updated = parseLine(prev, line);
        if (!updated.equals(prev)) {
            latestReport = updated;
            if (!prev.pipelineClass().equals(updated.pipelineClass())
                    && updated.pipelineClass().startsWith("com.")) {
                logPipelineBanner(updated);
            }
        }
    }

    private static void logPipelineBanner(PipelineReport report) {
        if (report.softwareFallback()) {
            LOG.log(Level.SEVERE,
                    "SOFTWARE RENDERING FALLBACK ACTIVE: " + report.pipelineClass()
                            + " — expect degraded smoothness; check GPU driver or prism.order");
        } else {
            LOG.info("Active Prism pipeline: " + report.pipelineClass()
                    + " (" + report.displayName() + ", init order=" + report.initOrder() + ")");
        }
    }

    private static boolean shouldSuppressUnrequestedPrismSpam(String line) {
        if (userVerboseRequested || line == null) {
            return false;
        }
        String t = line.trim();
        return t.startsWith("Prism pipeline")
                || t.startsWith("Using Double Precision")
                || t.startsWith("Using dirty region")
                || t.startsWith("Not using texture mask")
                || t.startsWith("Not forcing power")
                || t.startsWith("Using hardware")
                || t.startsWith("Opting in for")
                || t.startsWith("Not forcing UploadingPainter")
                || t.startsWith("Loading native")
                || t.startsWith("Succeeded: Loading")
                || t.startsWith("(X) Got class")
                || t.startsWith("Initialized prism")
                || t.startsWith("Maximum supported texture")
                || t.startsWith("Maximum texture size")
                || t.startsWith("vsync:")
                || t.startsWith("MTLResourceFactory:")
                || t.startsWith("Growing pool")
                || t.startsWith("QuantumRenderer:")
                || t.startsWith("ES2Vram")
                || t.startsWith("PPSRenderer:")
                || t.startsWith("new alphas with length")
                || t.startsWith("Graphics Pipeline");
    }

    private static final class LineMonitorStream extends OutputStream {

        private final PrintStream delegate;
        private final boolean checkErrors;
        private final ByteArrayOutputStream lineBuf = new ByteArrayOutputStream(256);

        LineMonitorStream(PrintStream delegate, boolean checkErrors) {
            this.delegate = delegate;
            this.checkErrors = checkErrors;
        }

        @Override
        public synchronized void write(int b) {
            if (b == '\n') {
                flushLine();
            } else if (b != '\r') {
                lineBuf.write(b);
            }
        }

        @Override
        public synchronized void write(byte[] b, int off, int len) {
            for (int i = off; i < off + len; i++) {
                write(b[i]);
            }
        }

        private void flushLine() {
            String line = lineBuf.toString(StandardCharsets.UTF_8);
            lineBuf.reset();
            onOutputLine(line);
            if (!checkErrors || !shouldSuppressUnrequestedPrismSpam(line)) {
                delegate.println(line);
            }
        }
    }
}
