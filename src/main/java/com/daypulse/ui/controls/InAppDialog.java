package com.daypulse.ui.controls;

import com.daypulse.ui.Motion;
import javafx.animation.FadeTransition;
import javafx.animation.ParallelTransition;
import javafx.animation.ScaleTransition;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;

/**
 * In-app modal dialog overlay rendered atop a {@link StackPane} host with a translucent scrim,
 * GPU scale+fade card entrance, Escape dismissal, and zero OS alert popup interruptions.
 */
public class InAppDialog extends StackPane {

    private final StackPane host;
    private final StackPane scrim = new StackPane();
    private final VBox card = new VBox(16);
    private boolean dismissed;

    public InAppDialog(
            StackPane host,
            String title,
            SvgIcons.Icon badgeIcon,
            Node body,
            String primaryLabel,
            Runnable onPrimary,
            String secondaryLabel,
            Runnable onSecondary,
            ModernSlider.AccentTone tone) {
        this.host = host;

        getStyleClass().add("dp-dialog-layer");
        setAlignment(Pos.CENTER);
        setAccessibleText(title == null ? "Dialog" : title);

        scrim.getStyleClass().add("dp-dialog-scrim");
        scrim.setOnMouseClicked(e -> {
            if (e.getTarget() == scrim) {
                dismiss();
            }
        });

        card.getStyleClass().addAll("dp-dialog-card", "elevated-surface");
        if (tone != null) {
            card.getStyleClass().add(tone.styleClass());
        }
        card.setMaxWidth(440);
        card.setMinWidth(320);
        card.setMaxHeight(Region.USE_PREF_SIZE);
        card.setPadding(new Insets(22, 24, 20, 24));
        card.setOnMouseClicked(e -> e.consume());

        HBox header = new HBox(10);
        header.setAlignment(Pos.CENTER_LEFT);
        if (badgeIcon != null) {
            StackPane badge = new StackPane(SvgIcons.sized(badgeIcon, 16));
            badge.getStyleClass().add("dp-dialog-badge");
            header.getChildren().add(badge);
        }
        Label titleLbl = new Label(title == null ? "" : title);
        titleLbl.getStyleClass().addAll("type-16", "type-bold", "dp-text");
        titleLbl.setWrapText(true);
        titleLbl.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(titleLbl, Priority.ALWAYS);

        IconButton closeBtn = new IconButton(SvgIcons.Icon.CLOSE, "Close dialog");
        closeBtn.setOnAction(e -> dismiss());

        header.getChildren().addAll(titleLbl, closeBtn);
        card.getChildren().add(header);

        if (body != null) {
            card.getChildren().add(body);
        }

        HBox footer = new HBox(10);
        footer.setAlignment(Pos.CENTER_RIGHT);

        Button cancelBtn = null;
        if (secondaryLabel != null && !secondaryLabel.isBlank()) {
            cancelBtn = new Button(secondaryLabel);
            cancelBtn.getStyleClass().addAll("dp-secondary-btn", "type-13", "type-medium");
            cancelBtn.setOnAction(e -> {
                dismiss();
                if (onSecondary != null) {
                    onSecondary.run();
                }
            });
            footer.getChildren().add(cancelBtn);
        }

        Button confirmBtn = new Button(
                (primaryLabel == null || primaryLabel.isBlank()) ? "OK" : primaryLabel);
        confirmBtn.getStyleClass().addAll("dp-primary-btn", "type-13", "type-semibold");
        confirmBtn.setDefaultButton(true);
        confirmBtn.setOnAction(e -> {
            dismiss();
            if (onPrimary != null) {
                onPrimary.run();
            }
        });
        footer.getChildren().add(confirmBtn);
        card.getChildren().add(footer);

        getChildren().addAll(scrim, card);

        addEventFilter(KeyEvent.KEY_PRESSED, event -> {
            if (event.getCode() == KeyCode.ESCAPE) {
                dismiss();
                event.consume();
            }
        });
    }

    public static InAppDialog info(
            StackPane host,
            String title,
            String message,
            ModernSlider.AccentTone tone) {
        Label msg = new Label(message == null ? "" : message);
        msg.getStyleClass().addAll("type-13", "dp-text-muted");
        msg.setWrapText(true);
        InAppDialog dialog = new InAppDialog(
                host, title, SvgIcons.Icon.SPARKLES, msg, "Done", null, null, null, tone);
        dialog.show();
        return dialog;
    }

    public static InAppDialog confirm(
            StackPane host,
            String title,
            String message,
            String confirmLabel,
            String cancelLabel,
            ModernSlider.AccentTone tone,
            Runnable onConfirm) {
        Label msg = new Label(message == null ? "" : message);
        msg.getStyleClass().addAll("type-13", "dp-text-muted");
        msg.setWrapText(true);
        InAppDialog dialog = new InAppDialog(
                host,
                title,
                SvgIcons.Icon.ALERT_TRIANGLE,
                msg,
                confirmLabel,
                onConfirm,
                cancelLabel,
                null,
                tone);
        dialog.show();
        return dialog;
    }

    public static InAppDialog custom(
            StackPane host,
            String title,
            Node body,
            String primaryLabel,
            Runnable onPrimary,
            String secondaryLabel) {
        InAppDialog dialog = new InAppDialog(
                host,
                title,
                null,
                body,
                primaryLabel,
                onPrimary,
                secondaryLabel,
                null,
                ModernSlider.AccentTone.AMBER);
        dialog.show();
        return dialog;
    }

    public void show() {
        if (host == null) {
            return;
        }
        dismissed = false;
        if (!host.getChildren().contains(this)) {
            host.getChildren().add(this);
        }
        requestFocus();

        if (Motion.isReduceMotion()) {
            scrim.setOpacity(1.0);
            card.setOpacity(1.0);
            card.setScaleX(1.0);
            card.setScaleY(1.0);
            return;
        }

        scrim.setOpacity(0.0);
        Motion.fadeIn(scrim, Motion.FAST, null);
        Motion.pop(card);
    }

    public void dismiss() {
        if (dismissed) {
            return;
        }
        dismissed = true;
        if (host == null) {
            return;
        }
        if (Motion.isReduceMotion()) {
            host.getChildren().remove(this);
            return;
        }

        FadeTransition scrimFade = new FadeTransition(Motion.INSTANT, scrim);
        scrimFade.setToValue(0.0);
        scrimFade.setInterpolator(Motion.ACCELERATE);

        FadeTransition cardFade = new FadeTransition(Motion.INSTANT, card);
        cardFade.setToValue(0.0);
        cardFade.setInterpolator(Motion.ACCELERATE);

        ScaleTransition cardScale = new ScaleTransition(Motion.INSTANT, card);
        cardScale.setToX(0.95);
        cardScale.setToY(0.95);
        cardScale.setInterpolator(Motion.ACCELERATE);

        ParallelTransition exit = new ParallelTransition(scrimFade, cardFade, cardScale);
        exit.setOnFinished(e -> host.getChildren().remove(this));
        exit.play();
    }

    public boolean isDismissed() {
        return dismissed;
    }
}
