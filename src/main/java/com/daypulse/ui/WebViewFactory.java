package com.daypulse.ui;

import javafx.application.Platform;
import javafx.concurrent.Worker;
import javafx.scene.web.WebEngine;
import javafx.scene.web.WebView;
import org.w3c.dom.Document;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;
import org.w3c.dom.events.EventListener;
import org.w3c.dom.events.EventTarget;
import org.w3c.dom.html.HTMLAnchorElement;

import java.util.Objects;
import java.util.function.Consumer;
import com.daypulse.io.HtmlEscape;

/**
 * Creates hardened {@link WebView} instances with JavaScript disabled and
 * external link clicks routed safely to the system browser.
 */
public final class WebViewFactory {

    private WebViewFactory() {
    }

    /**
     * Builds a sandboxed {@link WebView} whose JavaScript engine is disabled and
     * whose links open through {@code externalOpener} rather than navigating in-app.
     *
     * @param externalOpener callback receiving validated http/https URLs (typically {@code HostServices::showDocument})
     * @return configured WebView instance
     */
    public static WebView createSandboxed(Consumer<String> externalOpener) {
        Objects.requireNonNull(externalOpener, "externalOpener must not be null");
        WebView webView = new WebView();
        webView.setContextMenuEnabled(false);

        WebEngine engine = webView.getEngine();
        // Digest and local HTML views are pure HTML+CSS+SVG; disabling JS blocks script execution.
        engine.setJavaScriptEnabled(false);

        attachDomLinkInterceptor(engine, externalOpener);
        attachNavigationGuard(engine, externalOpener);
        return webView;
    }

    private static void attachDomLinkInterceptor(WebEngine engine, Consumer<String> externalOpener) {
        engine.getLoadWorker().stateProperty().addListener((obs, oldState, newState) -> {
            if (newState != Worker.State.SUCCEEDED) {
                return;
            }
            Document doc = engine.getDocument();
            if (doc == null) {
                return;
            }
            NodeList anchors = doc.getElementsByTagName("a");
            EventListener clickListener = event -> {
                event.preventDefault();
                if (event.getCurrentTarget() instanceof HTMLAnchorElement) {
                    HTMLAnchorElement anchor = (HTMLAnchorElement) event.getCurrentTarget();
                    openIfAllowed(anchor.getHref(), externalOpener);
                }
            };
            for (int i = 0; i < anchors.getLength(); i++) {
                Node item = anchors.item(i);
                if (item instanceof EventTarget) {
                    EventTarget target = (EventTarget) item;
                    target.addEventListener("click", clickListener, false);
                }
            }
        });
    }

    private static void attachNavigationGuard(WebEngine engine, Consumer<String> externalOpener) {
        engine.locationProperty().addListener((obs, oldLocation, newLocation) -> {
            if (newLocation == null || newLocation.isBlank() || "about:blank".equals(newLocation)) {
                return;
            }
            if (HtmlEscape.isAllowedExternalUrl(newLocation)) {
                // Cancel any accidental in-app navigation and hand the URL to the OS browser.
                Platform.runLater(() -> {
                    engine.getLoadWorker().cancel();
                    openIfAllowed(newLocation, externalOpener);
                });
            }
        });
    }

    private static void openIfAllowed(String url, Consumer<String> externalOpener) {
        if (HtmlEscape.isAllowedExternalUrl(url)) {
            externalOpener.accept(url.trim());
        }
    }
}
