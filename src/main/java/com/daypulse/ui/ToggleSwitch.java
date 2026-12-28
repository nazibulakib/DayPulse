package com.daypulse.ui;

import javafx.animation.ScaleTransition;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.beans.value.ChangeListener;
import javafx.geometry.Insets;
import javafx.geometry.NodeOrientation;
import javafx.geometry.Pos;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Label;
import javafx.scene.control.Skin;
import javafx.scene.control.SkinBase;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.event.EventHandler;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;

/**
 * Accessible boolean switch built atop {@link CheckBox} so JavaFX bindings and semantics work
 * unchanged, paired with a custom GPU-animated sliding and press-stretching thumb skin.
 */
public class ToggleSwitch extends CheckBox {

    private final ObjectProperty<ModernSlider.AccentTone> accentTone =
            new SimpleObjectProperty<>(ModernSlider.AccentTone.AMBER);

    public ToggleSwitch() {
        this("");
    }

    public ToggleSwitch(String text) {
        super(text == null ? "" : text);
        getStyleClass().remove("check-box");
        getStyleClass().addAll("toggle-switch", ModernSlider.AccentTone.AMBER.styleClass());
        setFocusTraversable(true);
        if (text != null && !text.isBlank()) {
            setAccessibleText(text);
        } else {
            setAccessibleText("Toggle switch");
        }

        accentTone.addListener((obs, oldTone, newTone) -> {
            if (oldTone != null) {
                getStyleClass().remove(oldTone.styleClass());
            }
            if (newTone != null && !getStyleClass().contains(newTone.styleClass())) {
                getStyleClass().add(newTone.styleClass());
            }
        });
    }

    public ModernSlider.AccentTone getAccentTone() {
        return accentTone.get();
    }

    public void setAccentTone(ModernSlider.AccentTone tone) {
        accentTone.set(tone == null ? ModernSlider.AccentTone.AMBER : tone);
    }

    public ObjectProperty<ModernSlider.AccentTone> accentToneProperty() {
        return accentTone;
    }

    @Override
    protected Skin<?> createDefaultSkin() {
        return new ToggleSwitchSkin(this);
    }

    /**
     * Pure layout helper: computes the thumb's left X offset inside the switch track.
     */
    public static double thumbOffsetX(
            double trackWidth, double thumbSize, double inset, double ratio, boolean rtl) {
        double clamped = Math.max(0.0, Math.min(1.0, ratio));
        double effectiveRatio = rtl ? (1.0 - clamped) : clamped;
        double travel = Math.max(0.0, trackWidth - thumbSize - (2.0 * inset));
        return inset + (travel * effectiveRatio);
    }

    private static final class ToggleSwitchSkin extends SkinBase<CheckBox> {

        private static final double TRACK_WIDTH = 42.0;
        private static final double TRACK_HEIGHT = 24.0;
        private static final double THUMB_SIZE = 18.0;
        private static final double THUMB_INSET = 3.0;

        private final HBox root = new HBox(10);
        private final StackPane switchBox = new StackPane();
        private final Region track = new Region();
        private final Region halo = new Region();
        private final Region thumb = new Region();
        private final Label captionLabel = new Label();

        private final Motion.SpringValue ratioSpring;
        private final FrameClock.FrameListener frameListener = this::onFrame;
        private boolean animating;
        private ScaleTransition activeStretch;

        private final ChangeListener<Boolean> selectedListener = (obs, ov, nv) -> syncTarget();
        private final ChangeListener<String> textListener = (obs, ov, nv) -> syncText(nv);
        private final ChangeListener<NodeOrientation> rtlListener = (obs, ov, nv) -> applyVisuals();
        private final EventHandler<MouseEvent> mousePressedHandler;
        private final EventHandler<MouseEvent> mouseReleasedHandler;
        private final EventHandler<MouseEvent> mouseExitedHandler;
        private final EventHandler<KeyEvent> keyPressedHandler;
        private final EventHandler<KeyEvent> keyReleasedHandler;

        ToggleSwitchSkin(ToggleSwitch control) {
            super(control);

            double initial = control.isSelected() ? 1.0 : 0.0;
            ratioSpring = new Motion.SpringValue(initial, 34.0);

            track.getStyleClass().add("toggle-switch-track");
            track.setMinSize(TRACK_WIDTH, TRACK_HEIGHT);
            track.setPrefSize(TRACK_WIDTH, TRACK_HEIGHT);
            track.setMaxSize(TRACK_WIDTH, TRACK_HEIGHT);

            halo.getStyleClass().add("toggle-switch-halo");
            halo.setManaged(false);
            halo.setMouseTransparent(true);
            halo.resizeRelocate(0, (TRACK_HEIGHT - 26.0) / 2.0, 26.0, 26.0);

            thumb.getStyleClass().add("toggle-switch-thumb");
            thumb.setManaged(false);
            thumb.setMouseTransparent(true);
            thumb.resizeRelocate(0, THUMB_INSET, THUMB_SIZE, THUMB_SIZE);

            switchBox.getStyleClass().add("toggle-switch-box");
            switchBox.setMinSize(TRACK_WIDTH, TRACK_HEIGHT);
            switchBox.setPrefSize(TRACK_WIDTH, TRACK_HEIGHT);
            switchBox.setMaxSize(TRACK_WIDTH, TRACK_HEIGHT);
            switchBox.getChildren().addAll(track, halo, thumb);

            captionLabel.getStyleClass().addAll("toggle-switch-label", "type-13");
            captionLabel.setMinWidth(Region.USE_PREF_SIZE);
            syncText(control.getText());

            root.setAlignment(Pos.CENTER_LEFT);
            root.setPadding(Insets.EMPTY);
            root.getChildren().addAll(switchBox, captionLabel);
            getChildren().add(root);

            control.selectedProperty().addListener(selectedListener);
            control.textProperty().addListener(textListener);
            control.effectiveNodeOrientationProperty().addListener(rtlListener);

            mousePressedHandler = e -> {
                if (e.getButton() != MouseButton.PRIMARY || control.isDisabled()) {
                    return;
                }
                control.requestFocus();
                control.arm();
                applyPressStretch(true);
                e.consume();
            };
            mouseReleasedHandler = e -> {
                if (e.getButton() != MouseButton.PRIMARY) {
                    return;
                }
                applyPressStretch(false);
                boolean inside = control.contains(e.getX(), e.getY());
                if (!control.isDisabled() && control.isArmed() && inside) {
                    control.fire();
                }
                control.disarm();
                e.consume();
            };
            mouseExitedHandler = e -> {
                if (!control.isPressed()) {
                    applyPressStretch(false);
                }
            };
            keyPressedHandler = e -> {
                if ((e.getCode() == KeyCode.SPACE || e.getCode() == KeyCode.ENTER) && !control.isDisabled()) {
                    control.arm();
                    applyPressStretch(true);
                    e.consume();
                }
            };
            keyReleasedHandler = e -> {
                if ((e.getCode() == KeyCode.SPACE || e.getCode() == KeyCode.ENTER) && !control.isDisabled()) {
                    applyPressStretch(false);
                    if (control.isArmed()) {
                        control.fire();
                        control.disarm();
                    }
                    e.consume();
                }
            };

            control.addEventHandler(MouseEvent.MOUSE_PRESSED, mousePressedHandler);
            control.addEventHandler(MouseEvent.MOUSE_RELEASED, mouseReleasedHandler);
            control.addEventHandler(MouseEvent.MOUSE_EXITED, mouseExitedHandler);
            control.addEventHandler(KeyEvent.KEY_PRESSED, keyPressedHandler);
            control.addEventHandler(KeyEvent.KEY_RELEASED, keyReleasedHandler);

            applyVisuals();
        }

        private void syncText(String text) {
            boolean hasText = text != null && !text.isEmpty();
            captionLabel.setText(hasText ? text : "");
            captionLabel.setVisible(hasText);
            captionLabel.setManaged(hasText);
            root.setSpacing(hasText ? 10 : 0);
        }

        private void syncTarget() {
            CheckBox control = getSkinnable();
            if (control == null) {
                return;
            }
            double target = control.isSelected() ? 1.0 : 0.0;
            if (Motion.isReduceMotion()) {
                ratioSpring.snapTo(target);
                stopLoop();
                applyVisuals();
            } else {
                ratioSpring.setTarget(target);
                startLoop();
            }
        }

        private void applyPressStretch(boolean pressed) {
            if (Motion.isReduceMotion()) {
                thumb.setScaleX(1.0);
                thumb.setScaleY(1.0);
                return;
            }
            if (activeStretch != null) {
                activeStretch.stop();
            }
            ScaleTransition st = new ScaleTransition(Motion.INSTANT, thumb);
            st.setToX(pressed ? 1.22 : 1.0);
            st.setToY(pressed ? 0.92 : 1.0);
            st.setInterpolator(Motion.STANDARD);
            activeStretch = st;
            st.play();
        }

        private void startLoop() {
            if (!animating) {
                animating = true;
                FrameClock.getInstance().register(frameListener);
            }
        }

        private void stopLoop() {
            if (animating) {
                animating = false;
                FrameClock.getInstance().unregister(frameListener);
            }
        }

        private void onFrame(double dtSeconds, long nowNanos) {
            boolean moving = ratioSpring.step(dtSeconds);
            applyVisuals();
            if (!moving) {
                stopLoop();
            }
        }

        private void applyVisuals() {
            CheckBox control = getSkinnable();
            if (control == null) {
                return;
            }
            boolean rtl = control.getEffectiveNodeOrientation() == NodeOrientation.RIGHT_TO_LEFT;
            double x = thumbOffsetX(TRACK_WIDTH, THUMB_SIZE, THUMB_INSET, ratioSpring.getValue(), rtl);
            thumb.setTranslateX(x);
            halo.setTranslateX(x - ((26.0 - THUMB_SIZE) / 2.0));
        }

        @Override
        public void dispose() {
            stopLoop();
            if (activeStretch != null) {
                activeStretch.stop();
            }
            CheckBox control = getSkinnable();
            if (control != null) {
                control.selectedProperty().removeListener(selectedListener);
                control.textProperty().removeListener(textListener);
                control.effectiveNodeOrientationProperty().removeListener(rtlListener);
                control.removeEventHandler(MouseEvent.MOUSE_PRESSED, mousePressedHandler);
                control.removeEventHandler(MouseEvent.MOUSE_RELEASED, mouseReleasedHandler);
                control.removeEventHandler(MouseEvent.MOUSE_EXITED, mouseExitedHandler);
                control.removeEventHandler(KeyEvent.KEY_PRESSED, keyPressedHandler);
                control.removeEventHandler(KeyEvent.KEY_RELEASED, keyReleasedHandler);
            }
            super.dispose();
        }
    }
}
