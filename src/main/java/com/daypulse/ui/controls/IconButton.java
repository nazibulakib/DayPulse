package com.daypulse.ui.controls;

import com.daypulse.ui.Motion;
import javafx.animation.FadeTransition;
import javafx.animation.ParallelTransition;
import javafx.animation.ScaleTransition;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Tooltip;
import javafx.scene.input.KeyCode;
import javafx.scene.layout.StackPane;
import javafx.scene.shape.Circle;

/**
 * Tactile circular/pill icon button combining crisp Lucide {@link SvgIcons}, press-scale feedback,
 * CSS hover glow, focus ring, and a subtle GPU ripple on click or keyboard activation
 * (disabled automatically under Reduce Motion).
 */
public class IconButton extends Button {

    private final StackPane graphicWrap = new StackPane();
    private final Circle rippleCircle = new Circle(10);
    private Node currentIcon;
    private ParallelTransition activeRipple;
    private ScaleTransition activePress;

    public IconButton(SvgIcons.Icon icon, String accessibleName) {
        this(SvgIcons.sized(icon, 16), accessibleName, null);
    }

    public IconButton(SvgIcons.Icon icon, String accessibleName, String tooltipText) {
        this(SvgIcons.sized(icon, 16), accessibleName, tooltipText);
    }

    public IconButton(Node customIcon, String accessibleName, String tooltipText) {
        getStyleClass().add("dp-icon-button");
        setFocusTraversable(true);
        setAccessibleText(accessibleName);
        if (tooltipText != null && !tooltipText.isBlank()) {
            Tooltip tip = ModernTooltip.create(tooltipText);
            setTooltip(tip);
        }

        rippleCircle.getStyleClass().add("dp-icon-ripple");
        rippleCircle.setManaged(false);
        rippleCircle.setMouseTransparent(true);
        rippleCircle.setOpacity(0.0);
        rippleCircle.setRadius(14);

        this.currentIcon = customIcon;
        if (customIcon != null) {
            graphicWrap.getChildren().addAll(rippleCircle, customIcon);
        } else {
            graphicWrap.getChildren().add(rippleCircle);
        }
        setGraphic(graphicWrap);

        installInteractions();
    }

    public void setIcon(SvgIcons.Icon icon, double targetPx) {
        setIconNode(SvgIcons.sized(icon, targetPx));
    }

    public void setIconNode(Node iconNode) {
        if (currentIcon != null) {
            graphicWrap.getChildren().remove(currentIcon);
        }
        currentIcon = iconNode;
        if (iconNode != null) {
            graphicWrap.getChildren().add(iconNode);
        }
    }

    public void setActiveToggled(boolean active) {
        if (active) {
            if (!getStyleClass().contains("dp-icon-button-active")) {
                getStyleClass().add("dp-icon-button-active");
            }
        } else {
            getStyleClass().remove("dp-icon-button-active");
        }
    }

    private void installInteractions() {
        setOnMousePressed(e -> {
            if (!isDisabled()) {
                animatePress(0.92);
                triggerRipple();
            }
        });
        setOnMouseReleased(e -> animatePress(1.0));
        setOnMouseExited(e -> animatePress(1.0));
        setOnKeyPressed(e -> {
            if (!isDisabled() && (e.getCode() == KeyCode.SPACE || e.getCode() == KeyCode.ENTER)) {
                triggerRipple();
            }
        });
    }

    private void animatePress(double targetScale) {
        if (Motion.isReduceMotion()) {
            setScaleX(1.0);
            setScaleY(1.0);
            return;
        }
        if (activePress != null) {
            activePress.stop();
        }
        activePress = new ScaleTransition(Motion.FAST, this);
        activePress.setToX(targetScale);
        activePress.setToY(targetScale);
        activePress.setInterpolator(Motion.DECELERATE);
        activePress.play();
    }

    private void triggerRipple() {
        if (Motion.isReduceMotion()) {
            return;
        }
        if (activeRipple != null) {
            activeRipple.stop();
        }
        rippleCircle.relocate(graphicWrap.getWidth() / 2.0 - rippleCircle.getRadius(),
                graphicWrap.getHeight() / 2.0 - rippleCircle.getRadius());
        rippleCircle.setScaleX(0.35);
        rippleCircle.setScaleY(0.35);
        rippleCircle.setOpacity(0.45);

        ScaleTransition expand = new ScaleTransition(Motion.BASE, rippleCircle);
        expand.setToX(1.75);
        expand.setToY(1.75);
        expand.setInterpolator(Motion.DECELERATE);

        FadeTransition fade = new FadeTransition(Motion.BASE, rippleCircle);
        fade.setFromValue(0.45);
        fade.setToValue(0.0);
        fade.setInterpolator(Motion.ACCELERATE);

        activeRipple = new ParallelTransition(expand, fade);
        activeRipple.setOnFinished(e -> rippleCircle.setOpacity(0.0));
        activeRipple.play();
    }
}
