package com.daypulse.app;

import com.daypulse.ui.PrismDiagnostics;

/**
 * Non-Application entry point required when running JavaFX on the classpath
 * without a {@code module-info.java}.
 */
public final class Launcher {

    private Launcher() {
    }

    public static void main(String[] args) {
        PrismDiagnostics.installStartupCapture();
        DayPulseApp.launchApp(args);
    }
}
