package com.daypulse.module;

import com.daypulse.app.AppContext;
import com.daypulse.app.ModuleRegistry;
import com.daypulse.core.DayPulseModule;
import com.daypulse.core.DigestSection;
import com.daypulse.core.MotionSettings;
import com.daypulse.core.ThemeMode;
import com.daypulse.data.AtomicFiles;
import com.daypulse.ui.FrameClock;
import com.daypulse.ui.Motion;
import com.daypulse.ui.controls.IconButton;
import com.daypulse.ui.controls.ModernTooltip;
import com.daypulse.ui.controls.SvgIcons;
import com.daypulse.util.TimeUtil;
import com.daypulse.util.VaultException;
import com.daypulse.web.DigestBuilder;
import com.daypulse.web.WebViewFactory;
import javafx.animation.FadeTransition;
import javafx.animation.ParallelTransition;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.print.PrinterJob;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.web.WebView;
import javafx.stage.FileChooser;
import javafx.util.Duration;

import java.io.File;
import java.time.LocalDate;
import java.util.List;
import java.util.function.Consumer;

/**
 * Right-side slide-over drawer hosting the Daily Life Digest inside a sandboxed {@link WebView}
 * (JavaScript disabled, external links delegated cleanly to OS browser) with zero-network HTML
 * export and native print support.
 */
public class DigestOverlay extends StackPane {

    private static final double DRAWER_WIDTH = 490.0;

    private final Region scrim = new Region();
    private final VBox drawer = new VBox();
    private final StackPane webContainer = new StackPane();

    private final AppContext context;
    private final ModuleRegistry registry;
    private final MotionSettings motionSettings;
    private final Consumer<String> externalOpener;
    private final Consumer<String> toastNotifier;

    private WebView webView;
    private ThemeMode themeMode = ThemeMode.DARK;
    private String cityName = "Dhaka";
    private String latestRenderedHtml = "";
    private boolean open = false;
    private Runnable onCloseCallback;

    private final Motion.SpringValue drawerXSpring = new Motion.SpringValue(DRAWER_WIDTH, 24.0);
    private final FrameClock.FrameListener drawerFrameListener = this::onDrawerSpringTick;
    private boolean drawerAnimating = false;
    private boolean pendingRenderOnSettle = false;
    private FadeTransition activeScrimFade;
    private Motion.HeavyHandle activeHeavy;

    public DigestOverlay(
            AppContext context,
            ModuleRegistry registry,
            Consumer<String> externalOpener,
            Consumer<String> toastNotifier) {
        this.context = context;
        this.registry = registry;
        this.motionSettings = context.getMotionSettings();
        this.externalOpener = externalOpener;
        this.toastNotifier = toastNotifier;

        setVisible(false);
        setManaged(false);
        setPickOnBounds(true);
        setMinSize(0, 0);

        scrim.getStyleClass().add("scrim");
        scrim.setOpacity(0.0);
        scrim.setOnMouseClicked(e -> close());

        drawer.getStyleClass().addAll("digest-drawer");
        drawer.setPrefWidth(DRAWER_WIDTH);
        drawer.setMaxWidth(DRAWER_WIDTH);
        drawer.setMinSize(360, 0);
        drawer.setMaxHeight(Double.MAX_VALUE);
        drawer.setTranslateX(DRAWER_WIDTH);
        webContainer.setMinSize(0, 0);

        HBox header = buildHeader();
        VBox.setVgrow(webContainer, Priority.ALWAYS);
        drawer.getChildren().addAll(header, webContainer);

        StackPane.setAlignment(drawer, Pos.CENTER_RIGHT);
        getChildren().addAll(scrim, drawer);

        sceneProperty().addListener((o, ov, nv) -> {
            if (nv == null) {
                stopDrawerSpring();
            }
        });
    }

    private HBox buildHeader() {
        HBox header = new HBox(8);
        header.setAlignment(Pos.CENTER_LEFT);
        header.setPadding(new Insets(16, 18, 12, 20));

        Label title = new Label("Daily Digest");
        title.getStyleClass().addAll("font-serif", "type-20");

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        Button exportBtn = new Button("Export .html");
        exportBtn.getStyleClass().addAll("chip-btn", "type-12");
        exportBtn.setGraphic(SvgIcons.sized(SvgIcons.Icon.DOWNLOAD, 13));
        exportBtn.setGraphicTextGap(5);
        exportBtn.setTooltip(ModernTooltip.create("Save self-contained offline HTML report"));
        exportBtn.setOnAction(e -> exportHtmlToFile());

        Button printBtn = new Button("Print");
        printBtn.getStyleClass().addAll("chip-btn", "type-12");
        printBtn.setGraphic(SvgIcons.sized(SvgIcons.Icon.PRINTER, 13));
        printBtn.setGraphicTextGap(5);
        printBtn.setTooltip(ModernTooltip.create("Print Daily Digest"));
        printBtn.setOnAction(e -> printDigest());

        IconButton closeBtn = new IconButton(SvgIcons.Icon.CLOSE, "Close Daily Digest", "Close (Esc)");
        closeBtn.setOnAction(e -> close());

        header.getChildren().addAll(title, spacer, exportBtn, printBtn, closeBtn);
        return header;
    }

    /**
     * Pre-initializes the embedded WebView engine before the user first opens the drawer
     * so initial slide-over latency remains within the 16 ms frame budget.
     */
    public void prewarm() {
        if (webView == null) {
            ensureWebView();
            renderDigestContent();
        }
    }

    public boolean isOpen() {
        return open;
    }

    public void setOnCloseCallback(Runnable onCloseCallback) {
        this.onCloseCallback = onCloseCallback;
    }

    public void setThemeMode(ThemeMode themeMode) {
        this.themeMode = themeMode;
        if (webView != null && open) {
            renderDigestContent();
        }
    }

    public void setCityName(String cityName) {
        this.cityName = cityName;
        if (webView != null && open) {
            renderDigestContent();
        }
    }

    public void toggle() {
        if (open) {
            close();
        } else {
            open();
        }
    }

    public void open() {
        if (open) {
            return;
        }
        open = true;
        ensureWebView();

        setVisible(true);
        setManaged(true);

        boolean reduce = motionSettings.isReduceMotion() || Motion.isReduceMotion();
        stopDrawerSpring();
        if (activeScrimFade != null) {
            activeScrimFade.stop();
        }

        boolean needsDeferredWebRender = !reduce && !latestRenderedHtml.isEmpty();
        if (needsDeferredWebRender) {
            pendingRenderOnSettle = true;
        } else {
            pendingRenderOnSettle = false;
            renderDigestContent();
        }

        Duration scrimDur = reduce ? Motion.INSTANT : Motion.BASE;
        FadeTransition fadeScrim = new FadeTransition(scrimDur, scrim);
        fadeScrim.setFromValue(scrim.getOpacity());
        fadeScrim.setToValue(1.0);
        fadeScrim.setInterpolator(Motion.DECELERATE);
        activeScrimFade = fadeScrim;
        fadeScrim.play();

        if (!reduce) {
            activeHeavy = Motion.tryAcquireHeavy();
        }
        if (reduce || activeHeavy == null) {
            drawer.setTranslateX(0);
            drawerXSpring.snapTo(0.0);
            drawer.setOpacity(0);
            FadeTransition fadeDrawer = new FadeTransition(Motion.INSTANT, drawer);
            fadeDrawer.setToValue(1.0);
            fadeDrawer.setInterpolator(Motion.DECELERATE);
            fadeDrawer.play();
        } else {
            drawer.setOpacity(1.0);
            drawerXSpring.snapTo(DRAWER_WIDTH);
            drawerXSpring.setTarget(0.0);
            drawer.setTranslateX(DRAWER_WIDTH);
            startDrawerSpring();
        }
    }

    public void close() {
        if (!open) {
            return;
        }
        open = false;
        boolean reduce = motionSettings.isReduceMotion() || Motion.isReduceMotion();
        stopDrawerSpring();
        if (activeScrimFade != null) {
            activeScrimFade.stop();
        }

        FadeTransition fadeScrim = new FadeTransition(reduce ? Motion.INSTANT : Motion.FAST, scrim);
        fadeScrim.setFromValue(scrim.getOpacity());
        fadeScrim.setToValue(0.0);
        fadeScrim.setInterpolator(Motion.ACCELERATE);
        activeScrimFade = fadeScrim;

        if (reduce) {
            FadeTransition fadeDrawer = new FadeTransition(Motion.INSTANT, drawer);
            fadeDrawer.setToValue(0.0);
            fadeDrawer.setInterpolator(Motion.ACCELERATE);
            ParallelTransition group = new ParallelTransition(fadeScrim, fadeDrawer);
            group.setOnFinished(e -> finishClose());
            group.play();
        } else {
            fadeScrim.play();
            drawerXSpring.snapTo(drawer.getTranslateX());
            drawerXSpring.setTarget(DRAWER_WIDTH);
            startDrawerSpring();
        }
    }

    private void startDrawerSpring() {
        if (!drawerAnimating) {
            drawerAnimating = true;
            FrameClock.getInstance().register(drawerFrameListener);
        }
    }

    private void stopDrawerSpring() {
        if (drawerAnimating) {
            drawerAnimating = false;
            FrameClock.getInstance().unregister(drawerFrameListener);
        }
        if (activeHeavy != null) {
            activeHeavy.finish();
            activeHeavy = null;
        }
    }

    private void onDrawerSpringTick(double dtSeconds, long nowNanos) {
        boolean moving = drawerXSpring.step(dtSeconds);
        drawer.setTranslateX(drawerXSpring.getValue());
        if (!moving) {
            stopDrawerSpring();
            if (!open) {
                finishClose();
            } else {
                drawer.setTranslateX(0.0);
                if (pendingRenderOnSettle) {
                    pendingRenderOnSettle = false;
                    renderDigestContent();
                }
            }
        }
    }

    private void finishClose() {
        setVisible(false);
        setManaged(false);
        drawer.setOpacity(1.0);
        drawer.setTranslateX(DRAWER_WIDTH);
        if (onCloseCallback != null) {
            onCloseCallback.run();
        }
    }

    private void ensureWebView() {
        if (webView == null) {
            webView = WebViewFactory.createSandboxed(externalOpener);
            webView.setMinSize(0, 0);
            webView.setPrefHeight(200);
            webContainer.getChildren().setAll(webView);
        }
    }

    private String buildCurrentHtml() {
        List<DigestSection> sections = registry.getModules().stream()
                .map(DayPulseModule::toDigestSection)
                .toList();
        return DigestBuilder.buildHtml(
                themeMode,
                cityName,
                TimeUtil.todayInZone(context.getClock(), context.getSettings().city().zoneId()),
                context.getStreakTracker().getStreakState(),
                context.getStreakTracker().getTodayRecord(),
                sections,
                context.getLatestWeatherSnapshot(),
                context.getSettings().temperatureUnit());
    }

    private void renderDigestContent() {
        String html = buildCurrentHtml();
        if (html.equals(latestRenderedHtml)) {
            return;
        }
        this.latestRenderedHtml = html;
        webView.getEngine().loadContent(html);
    }

    private void exportHtmlToFile() {
        if (getScene() == null || getScene().getWindow() == null) {
            return;
        }
        String html = buildCurrentHtml();
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Export DayPulse Daily Digest");
        chooser.setInitialFileName("daypulse-digest-" + LocalDate.now(context.getClock()) + ".html");
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("Standalone HTML", "*.html"));
        File file = chooser.showSaveDialog(getScene().getWindow());
        if (file == null) {
            return;
        }
        try {
            AtomicFiles.writeAtomic(file.toPath(), html);
            toastNotifier.accept("Exported Digest HTML to " + file.getName());
        } catch (VaultException ex) {
            toastNotifier.accept("Digest export failed: " + ex.getMessage());
        }
    }

    private void printDigest() {
        ensureWebView();
        renderDigestContent();
        PrinterJob job = PrinterJob.createPrinterJob();
        if (job == null) {
            toastNotifier.accept("No system printer available.");
            return;
        }
        if (getScene() != null && getScene().getWindow() != null) {
            boolean proceed = job.showPrintDialog(getScene().getWindow());
            if (!proceed) {
                return;
            }
        }
        webView.getEngine().print(job);
        job.endJob();
        toastNotifier.accept("Sent Daily Digest to printer");
    }
}
