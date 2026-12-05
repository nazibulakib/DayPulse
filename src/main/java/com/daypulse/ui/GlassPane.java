package com.daypulse.ui;

import javafx.scene.Node;
import javafx.scene.layout.StackPane;

/**
 * Translucent glass container using gradient fill, 1 px light border, and soft shadow.
 */
public class GlassPane extends StackPane {

    public GlassPane() {
        getStyleClass().add("glass-pane");
    }

    public GlassPane(Node... children) {
        super(children);
        getStyleClass().add("glass-pane");
    }
}
