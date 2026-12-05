package com.daypulse.util;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.logging.FileHandler;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.logging.SimpleFormatter;

/**
 * Configures {@link java.util.logging} for the {@code com.daypulse} namespace to rotate
 * log files inside {@code ~/.daypulse/logs/}.
 */
public final class AppLogging {

    private static final int MAX_BYTES_PER_LOG = 2_000_000;
    private static final int LOG_FILE_COUNT = 3;

    private AppLogging() {
    }

    /**
     * Attaches a rotating {@link FileHandler} under {@code logsDir} if not already configured.
     */
    public static void configure(Path logsDir) {
        Logger rootLogger = Logger.getLogger("com.daypulse");
        for (Handler existing : rootLogger.getHandlers()) {
            if (existing instanceof FileHandler) {
                return;
            }
        }
        try {
            Files.createDirectories(logsDir);
            String pattern = logsDir.resolve("daypulse-%g.log").toString();
            FileHandler fileHandler = new FileHandler(pattern, MAX_BYTES_PER_LOG, LOG_FILE_COUNT, true);
            fileHandler.setFormatter(new SimpleFormatter());
            fileHandler.setLevel(Level.INFO);
            rootLogger.addHandler(fileHandler);
            rootLogger.setLevel(Level.INFO);
        } catch (IOException ex) {
            rootLogger.log(Level.WARNING, "Unable to open rotating log file in " + logsDir, ex);
        }
    }
}
