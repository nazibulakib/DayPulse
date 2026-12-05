package com.daypulse.ui;

import javafx.scene.Node;
import javafx.scene.layout.VBox;

/**
 * Padded glass card following DayPulse's 8-pt spacing grid and 20 px corner radius.
 */
public class Card extends VBox {

    public Card() {
        this(12);
    }

    public Card(double spacing, Node... children) {
        super(spacing, children);
        getStyleClass().add("glass-card");
    }
}
