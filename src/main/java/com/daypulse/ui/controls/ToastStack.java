package com.daypulse.ui.controls;

import com.daypulse.ui.Motion;
import javafx.animation.FadeTransition;
import javafx.animation.ParallelTransition;
import javafx.animation.PauseTransition;
import javafx.animation.TranslateTransition;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.util.Duration;

/**
 * Stackable non-blocking notification queue with semantic kinds, hover-to-pause auto-dismiss,
 * manual close button, optional inline action button, and GPU slide+fade transitions.
 */
public class ToastStack extends VBox {

    public enum Kind {
        INFO("toast-kind-info", SvgIcons.Icon.SPARKLES),
        SUCCESS("toast-kind-success", SvgIcons.Icon.CHECK),
        WARNING("toast-kind-warning", SvgIcons.Icon.ALERT_TRIANGLE),
        ERROR("toast-kind-error", SvgIcons.Icon.WIFI_OFF);

        private final String styleClass;
        private final SvgIcons.Icon icon;

        Kind(String styleClass, SvgIcons.Icon icon) {
            this.styleClass = styleClass;
            this.icon = icon;
        }

        public String styleClass() {
            return styleClass;
        }

        public SvgIcons.Icon icon() {
            return icon;
        }
    }

    private final int maxVisible;

    public ToastStack() {
        this(4);
    }

    public ToastStack(int maxVisible) {
        this.maxVisible = Math.max(1, maxVisible);
        getStyleClass().add("toast-stack");
        setAlignment(Pos.BOTTOM_RIGHT);
        setSpacing(8);
        setPadding(new Insets(16));
        setPickOnBounds(false);
        setMaxWidth(380);
        setMaxHeight(Region.USE_PREF_SIZE);
    }

    /**
     * Pure helper: returns how many oldest items must be evicted when adding a new toast.
     */
    public static int evictExcessCount(int currentSize, int maxAllowed) {
        if (maxAllowed <= 0) {
            return currentSize;
        }
        return Math.max(0, (currentSize + 1) - maxAllowed);
    }

    public void show(String message) {
        show(null, message, Kind.INFO, Duration.seconds(3.6));
    }

    public void show(String title, String message, Kind kind) {
        show(title, message, kind, Duration.seconds(3.8));
    }

    public void show(String title, String message, Kind kind, Duration autoDismiss) {
        showAction(title, message, kind, null, null, autoDismiss);
    }

    public void showAction(
            String title,
            String message,
            Kind kind,
            String actionLabel,
            Runnable onAction,
            Duration autoDismiss) {
        Kind resolvedKind = kind == null ? Kind.INFO : kind;
        int evict = evictExcessCount(getChildren().size(), maxVisible);
        for (int i = 0; i < evict && i < getChildren().size(); i++) {
            getChildren().remove(0);
        }

        HBox card = new HBox(10);
        card.getStyleClass().addAll("toast-card", resolvedKind.styleClass());
        card.setAlignment(Pos.CENTER_LEFT);
        card.setMaxWidth(360);

        HBox iconWrap = new HBox(SvgIcons.sized(resolvedKind.icon(), 16));
        iconWrap.getStyleClass().add("toast-icon-badge");
        iconWrap.setAlignment(Pos.CENTER);

        VBox textCol = new VBox(2);
        textCol.setAlignment(Pos.CENTER_LEFT);
        HBox.setHgrow(textCol, Priority.ALWAYS);
        if (title != null && !title.isBlank()) {
            Label titleLbl = new Label(title);
            titleLbl.getStyleClass().addAll("type-12", "type-semibold", "dp-text");
            titleLbl.setWrapText(true);
            textCol.getChildren().add(titleLbl);
        }
        if (message != null && !message.isBlank()) {
            Label msgLbl = new Label(message);
            msgLbl.getStyleClass().addAll("type-12", "dp-text-muted");
            msgLbl.setWrapText(true);
            textCol.getChildren().add(msgLbl);
        }

        card.getChildren().addAll(iconWrap, textCol);

        if (actionLabel != null && !actionLabel.isBlank() && onAction != null) {
            Button actionBtn = new Button(actionLabel);
            actionBtn.getStyleClass().addAll("dp-secondary-btn", "type-11", "type-semibold");
            actionBtn.setOnAction(e -> {
                onAction.run();
                dismissCard(card);
            });
            card.getChildren().add(actionBtn);
        }

        IconButton closeBtn = new IconButton(SvgIcons.Icon.CLOSE, "Dismiss toast");
        closeBtn.getStyleClass().add("toast-close-btn");
        closeBtn.setOnAction(e -> dismissCard(card));
        card.getChildren().add(closeBtn);

        getChildren().add(card);
        Motion.slideIn(card, 0, 12, Motion.FAST);

        if (autoDismiss != null && autoDismiss.greaterThan(Duration.ZERO)) {
            PauseTransition pause = new PauseTransition(autoDismiss);
            pause.setOnFinished(e -> dismissCard(card));
            card.hoverProperty().addListener((obs, ov, hovering) -> {
                if (hovering) {
                    pause.pause();
                } else {
                    pause.play();
                }
            });
            pause.play();
        }
    }

    public int getActiveCount() {
        return getChildren().size();
    }

    private void dismissCard(HBox card) {
        if (Boolean.TRUE.equals(card.getProperties().get("dpDismissed"))) {
            return;
        }
        card.getProperties().put("dpDismissed", Boolean.TRUE);
        if (!getChildren().contains(card)) {
            return;
        }
        if (Motion.isReduceMotion()) {
            getChildren().remove(card);
            return;
        }
        Motion.enableSpeedCache(card);
        FadeTransition fade = new FadeTransition(Motion.INSTANT, card);
        fade.setToValue(0.0);
        fade.setInterpolator(Motion.ACCELERATE);

        TranslateTransition slide = new TranslateTransition(Motion.INSTANT, card);
        slide.setToY(8.0);
        slide.setInterpolator(Motion.ACCELERATE);

        ParallelTransition group = new ParallelTransition(fade, slide);
        group.setOnFinished(e -> {
            Motion.clearSpeedCache(card);
            getChildren().remove(card);
        });
        group.play();
    }
}
