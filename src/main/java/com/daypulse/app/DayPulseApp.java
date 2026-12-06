package com.daypulse.app;

import com.daypulse.core.ThemeMode;
import com.daypulse.module.CookShiftModule;
import com.daypulse.module.MorningPulseModule;
import com.daypulse.module.SoundPulseModule;
import com.daypulse.module.VeriReadModule;
import com.daypulse.module.VitalityModule;
import com.daypulse.ui.FontLoader;
import com.daypulse.ui.PrismDiagnostics;
import javafx.application.Application;
import javafx.scene.Scene;
import javafx.scene.image.Image;
import javafx.stage.Stage;

import java.io.InputStream;
import java.net.URL;
import java.util.List;
import java.util.logging.Logger;

/**
 * Main JavaFX Application class for DayPulse.
 * Composes {@link AppContext}, loads bundled fonts, registers workspace modules,
 * applies CSS themes, and configures the responsive main window.
 */
public class DayPulseApp extends Application {

    private static final Logger LOG = Logger.getLogger(DayPulseApp.class.getName());
    private static final double DEFAULT_WIDTH = 1280.0;
    private static final double DEFAULT_HEIGHT = 800.0;
    private static final double MIN_WIDTH = 1100.0;
    private static final double MIN_HEIGHT = 700.0;

    private Scene scene;
    private ShellController shell;

    /**
     * Entry point called by {@link Launcher} so JavaFX starts safely in classpath mode.
     */
    public static void launchApp(String[] args) {
        PrismDiagnostics.installStartupCapture();
        launch(args);
    }

    @Override
    public void start(Stage stage) {
        FontLoader.loadBundledFonts();

        AppContext context = AppContext.createDefault();
        ModuleRegistry registry = new ModuleRegistry(List.of(
                new MorningPulseModule(context),
                new VeriReadModule(context),
                new CookShiftModule(context),
                new VitalityModule(context),
                new SoundPulseModule(context)
        ));

        shell = new ShellController(
                context,
                registry,
                url -> getHostServices().showDocument(url),
                this::applyTheme);

        scene = new Scene(shell.getRoot(), DEFAULT_WIDTH, DEFAULT_HEIGHT);
        applyTheme(context.resolveActiveThemeMode());
        shell.attachShortcuts(scene);

        stage.setTitle("DayPulse");
        stage.setScene(scene);
        stage.setMinWidth(MIN_WIDTH);
        stage.setMinHeight(MIN_HEIGHT);
        loadWindowIcon(stage);

        stage.iconifiedProperty().addListener((obs, o, minimized) -> shell.setWindowMinimized(minimized));
        stage.setOnCloseRequest(e -> shell.shutdown());
        stage.show();

        shell.start();
        if (getParameters().getRaw().contains("--autopilot")) {
            shell.startAutopilotBenchmark(true);
        }
    }

    private void applyTheme(ThemeMode mode) {
        if (scene == null) {
            return;
        }
        String themeUrl = requireStylesheet(mode.getStylesheetPath());
        if (scene.getStylesheets().size() == 3) {
            scene.getStylesheets().set(0, themeUrl);
        } else {
            scene.getStylesheets().setAll(
                    themeUrl,
                    requireStylesheet("/css/base.css"),
                    requireStylesheet("/css/components.css")
            );
        }
    }

    private String requireStylesheet(String path) {
        URL url = getClass().getResource(path);
        if (url == null) {
            throw new IllegalStateException("Missing stylesheet resource: " + path);
        }
        return url.toExternalForm();
    }

    private void loadWindowIcon(Stage stage) {
        try (InputStream stream = getClass().getResourceAsStream("/images/icon/daypulse-icon.png")) {
            if (stream != null) {
                stage.getIcons().add(new Image(stream));
            }
        } catch (Exception ex) {
            LOG.warning("Could not load window icon: " + ex.getMessage());
        }
    }
}
