package com.daypulse.ui.controls;

import com.daypulse.ui.Motion;
import javafx.animation.FadeTransition;
import javafx.animation.ParallelTransition;
import javafx.animation.ScaleTransition;
import javafx.application.Platform;
import javafx.collections.ObservableList;
import javafx.scene.Node;
import javafx.scene.control.ComboBox;
import javafx.scene.control.ListView;
import javafx.scene.control.skin.ComboBoxListViewSkin;

/**
 * Styled {@link ComboBox} with smooth fade + subtle scale popup entrance, thin overlay popup
 * scrollbars, and consistent theme tokens.
 */
public class ModernComboBox<T> extends ComboBox<T> {

    public ModernComboBox() {
        super();
        enhance(this);
    }

    public ModernComboBox(ObservableList<T> items) {
        super(items);
        enhance(this);
    }

    /**
     * Applies ModernComboBox styling, overlay popup scrollbars, and popup fade+scale motion
     * to any existing {@link ComboBox}.
     */
    public static <T> ComboBox<T> enhance(ComboBox<T> combo) {
        if (combo == null) {
            return null;
        }
        if (!combo.getStyleClass().contains("dp-combo")) {
            combo.getStyleClass().add("dp-combo");
        }
        if (!combo.getStyleClass().contains("modern-combo")) {
            combo.getStyleClass().add("modern-combo");
        }
        combo.setOnShown(e -> Platform.runLater(() -> animatePopup(combo)));
        return combo;
    }

    private static void animatePopup(ComboBox<?> combo) {
        if (!(combo.getSkin() instanceof ComboBoxListViewSkin<?> skin)) {
            return;
        }
        Node popupContent = skin.getPopupContent();
        if (popupContent == null) {
            return;
        }
        if (popupContent instanceof ListView<?> listView) {
            SmoothScroll.attachListView(listView);
        }
        if (Motion.isReduceMotion()) {
            popupContent.setOpacity(1.0);
            popupContent.setScaleX(1.0);
            popupContent.setScaleY(1.0);
            return;
        }
        popupContent.setOpacity(0.0);
        popupContent.setScaleX(0.97);
        popupContent.setScaleY(0.95);

        FadeTransition fade = new FadeTransition(Motion.FAST, popupContent);
        fade.setFromValue(0.0);
        fade.setToValue(1.0);
        fade.setInterpolator(Motion.DECELERATE);

        ScaleTransition scale = new ScaleTransition(Motion.FAST, popupContent);
        scale.setFromX(0.97);
        scale.setFromY(0.95);
        scale.setToX(1.0);
        scale.setToY(1.0);
        scale.setInterpolator(Motion.DECELERATE);

        ParallelTransition group = new ParallelTransition(fade, scale);
        group.setOnFinished(ev -> {
            popupContent.setOpacity(1.0);
            popupContent.setScaleX(1.0);
            popupContent.setScaleY(1.0);
        });
        group.play();
    }
}
