package com.daypulse.app;

/**
 * Non-Application entry point required when running JavaFX on the classpath
 * without a {@code module-info.java}.
 */
public final class Launcher {

    private Launcher() {
    }

    public static void main(String[] args) {
        DayPulseApp.launchApp(args);
    }
}
