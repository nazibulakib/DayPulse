package com.daypulse.ui;

import javafx.geometry.Pos;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.paint.Color;
import javafx.scene.shape.Circle;

/**
 * Rounded pill status chip with optional colored indicator dot.
 */
public class Chip extends HBox {

    private final Label label;
    private final Circle dot;

    public Chip(String text) {
        this(text, null, null);
    }

    public Chip(String text, String accentClass, Color dotColor) {
        super(6);
        setAlignment(Pos.CENTER);
        setMinSize(USE_PREF_SIZE, USE_PREF_SIZE);
        setMaxSize(USE_PREF_SIZE, USE_PREF_SIZE);
        getStyleClass().add("chip");
        if (accentClass != null && !accentClass.isBlank()) {
            getStyleClass().add(accentClass);
        }

        if (dotColor != null) {
            dot = new Circle(4, dotColor);
            getChildren().add(dot);
        } else {
            dot = null;
        }

        label = new Label(text);
        label.getStyleClass().add("chip-label");
        getChildren().add(label);
    }

    public void setText(String text) {
        label.setText(text);
    }

    public void setDotColor(Color color) {
        if (dot != null && color != null) {
            dot.setFill(color);
        }
    }
}
