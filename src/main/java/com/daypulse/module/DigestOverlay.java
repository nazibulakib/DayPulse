package com.daypulse.module;

import com.daypulse.core.MotionSettings;
import com.daypulse.core.ThemeMode;
import com.daypulse.ui.Icons;
import com.daypulse.ui.MotionTokens;
import com.daypulse.web.HtmlEscape;
import com.daypulse.web.WebViewFactory;
import javafx.animation.FadeTransition;
import javafx.animation.ParallelTransition;
import javafx.animation.TranslateTransition;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.web.WebView;
import javafx.util.Duration;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.function.Consumer;

/**
 * Right-side slide-over drawer hosting the Daily Life Digest inside a sandboxed {@link WebView}.
 * The WebView is created lazily when first opened to respect the active WebView budget.
 */
public class DigestOverlay extends StackPane {

    private static final double DRAWER_WIDTH = 460.0;
    private static final DateTimeFormatter DATE_FORMAT = DateTimeFormatter.ofPattern("EEEE, MMMM d, yyyy");

    private final Region scrim = new Region();
    private final VBox drawer = new VBox();
    private final StackPane webContainer = new StackPane();
    private final MotionSettings motionSettings;
    private final Consumer<String> externalOpener;

    private WebView webView;
    private ThemeMode themeMode = ThemeMode.DARK;
    private String cityName = "Dhaka";
    private boolean open = false;
    private Runnable onCloseCallback;

    public DigestOverlay(MotionSettings motionSettings, Consumer<String> externalOpener) {
        this.motionSettings = motionSettings;
        this.externalOpener = externalOpener;

        setVisible(false);
        setManaged(false);
        setPickOnBounds(true);

        scrim.getStyleClass().add("scrim");
        scrim.setOpacity(0.0);
        scrim.setOnMouseClicked(e -> close());

        drawer.getStyleClass().add("digest-drawer");
        drawer.setPrefWidth(DRAWER_WIDTH);
        drawer.setMaxWidth(DRAWER_WIDTH);
        drawer.setMinWidth(360);
        drawer.setTranslateX(DRAWER_WIDTH);

        HBox header = buildHeader();
        VBox.setVgrow(webContainer, Priority.ALWAYS);
        drawer.getChildren().addAll(header, webContainer);

        StackPane.setAlignment(drawer, Pos.CENTER_RIGHT);
        getChildren().addAll(scrim, drawer);
    }

    private HBox buildHeader() {
        HBox header = new HBox(12);
        header.setAlignment(Pos.CENTER_LEFT);
        header.setPadding(new Insets(18, 20, 14, 22));

        Label title = new Label("Daily Digest");
        title.getStyleClass().addAll("font-serif", "type-20");

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        Button closeBtn = new Button();
        closeBtn.setGraphic(Icons.closeIcon());
        closeBtn.getStyleClass().add("icon-btn");
        closeBtn.setAccessibleText("Close Daily Digest");
        closeBtn.setOnAction(e -> close());
        MotionTokens.installPressScale(closeBtn, motionSettings::isReduceMotion);

        header.getChildren().addAll(title, spacer, closeBtn);
        return header;
    }

    public boolean isOpen() {
        return open;
    }

    public void setOnCloseCallback(Runnable onCloseCallback) {
        this.onCloseCallback = onCloseCallback;
    }

    public void setThemeMode(ThemeMode themeMode) {
        this.themeMode = themeMode;
        if (webView != null) {
            renderPlaceholderContent();
        }
    }

    public void setCityName(String cityName) {
        this.cityName = cityName;
        if (webView != null) {
            renderPlaceholderContent();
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
        renderPlaceholderContent();

        setVisible(true);
        setManaged(true);

        boolean reduce = motionSettings.isReduceMotion();
        Duration duration = reduce ? Duration.millis(80) : MotionTokens.BASE;

        FadeTransition fadeScrim = new FadeTransition(duration, scrim);
        fadeScrim.setFromValue(scrim.getOpacity());
        fadeScrim.setToValue(1.0);
        fadeScrim.setInterpolator(MotionTokens.EASE_OUT);

        if (reduce) {
            drawer.setTranslateX(0);
            drawer.setOpacity(0);
            FadeTransition fadeDrawer = new FadeTransition(duration, drawer);
            fadeDrawer.setToValue(1.0);
            new ParallelTransition(fadeScrim, fadeDrawer).play();
        } else {
            drawer.setOpacity(1.0);
            TranslateTransition slideIn = new TranslateTransition(duration, drawer);
            slideIn.setFromX(DRAWER_WIDTH);
            slideIn.setToX(0);
            slideIn.setInterpolator(MotionTokens.EASE_OUT);
            new ParallelTransition(fadeScrim, slideIn).play();
        }
    }

    public void close() {
        if (!open) {
            return;
        }
        open = false;
        boolean reduce = motionSettings.isReduceMotion();
        Duration duration = reduce ? Duration.millis(80) : MotionTokens.FAST;

        FadeTransition fadeScrim = new FadeTransition(duration, scrim);
        fadeScrim.setFromValue(scrim.getOpacity());
        fadeScrim.setToValue(0.0);

        ParallelTransition group = new ParallelTransition(fadeScrim);
        if (reduce) {
            FadeTransition fadeDrawer = new FadeTransition(duration, drawer);
            fadeDrawer.setToValue(0.0);
            group.getChildren().add(fadeDrawer);
        } else {
            TranslateTransition slideOut = new TranslateTransition(duration, drawer);
            slideOut.setToX(DRAWER_WIDTH);
            slideOut.setInterpolator(MotionTokens.EASE_BOTH);
            group.getChildren().add(slideOut);
        }

        group.setOnFinished(e -> {
            setVisible(false);
            setManaged(false);
            drawer.setOpacity(1.0);
            if (onCloseCallback != null) {
                onCloseCallback.run();
            }
        });
        group.play();
    }

    private void ensureWebView() {
        if (webView == null) {
            webView = WebViewFactory.createSandboxed(externalOpener);
            webContainer.getChildren().setAll(webView);
        }
    }

    private void renderPlaceholderContent() {
        String css = readResource("/web/digest.css") + "\n" + readResource("/web/print.css");
        String template = readResource("/web/digest-placeholder.html");
        String rendered = template
                .replace("{{INLINE_CSS}}", css)
                .replace("{{THEME_CLASS}}", themeMode.getWebClass())
                .replace("{{DATE_LINE}}", HtmlEscape.escape(LocalDate.now().format(DATE_FORMAT)))
                .replace("{{CITY}}", HtmlEscape.escape(cityName));
        webView.getEngine().loadContent(rendered);
    }

    private static String readResource(String path) {
        try (InputStream stream = DigestOverlay.class.getResourceAsStream(path)) {
            if (stream == null) {
                return "";
            }
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException ex) {
            return "";
        }
    }
}
