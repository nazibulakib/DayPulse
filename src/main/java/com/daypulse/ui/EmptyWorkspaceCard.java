package com.daypulse.ui;

import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

import java.util.ArrayList;
import java.util.List;

/**
 * Reusable Phase 0 empty-state glass card rendered by placeholder workspace modules.
 * Displays the module badge, editorial title, summary, and subtle animated skeletons.
 */
public class EmptyWorkspaceCard extends VBox {

    private final List<Skeleton> skeletons = new ArrayList<>();

    public EmptyWorkspaceCard(
            String badgeText,
            String accentClass,
            String title,
            String subtitle,
            String phaseTag,
            List<String> plannedHighlights) {
        super(20);
        setAlignment(Pos.TOP_LEFT);
        setMaxWidth(760);
        setPadding(new Insets(28, 32, 32, 32));
        getStyleClass().add("glass-pane");

        HBox topRow = new HBox(10);
        topRow.setAlignment(Pos.CENTER_LEFT);
        Chip badge = new Chip(badgeText, accentClass, null);
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        Chip phaseChip = new Chip(phaseTag);
        topRow.getChildren().addAll(badge, spacer, phaseChip);

        Label heading = new Label(title);
        heading.getStyleClass().addAll("font-serif", "type-28");

        Label body = new Label(subtitle);
        body.getStyleClass().addAll("type-14", "text-muted");
        body.setWrapText(true);

        VBox previewCard = new VBox(12);
        previewCard.getStyleClass().add("glass-card-subtle");
        Label previewTitle = new Label("Planned capabilities");
        previewTitle.getStyleClass().add("type-12");

        VBox bullets = new VBox(6);
        for (String item : plannedHighlights) {
            Label line = new Label("•  " + item);
            line.getStyleClass().addAll("type-14", "text-muted");
            line.setWrapText(true);
            bullets.getChildren().add(line);
        }

        Skeleton bar1 = new Skeleton(320, 12);
        Skeleton bar2 = new Skeleton(220, 12);
        skeletons.add(bar1);
        skeletons.add(bar2);

        previewCard.getChildren().addAll(previewTitle, bullets, bar1, bar2);
        getChildren().addAll(topRow, heading, body, previewCard);
    }

    public void startSkeletons(boolean reduceMotion) {
        for (Skeleton skeleton : skeletons) {
            skeleton.start(reduceMotion);
        }
    }

    public void stopSkeletons() {
        for (Skeleton skeleton : skeletons) {
            skeleton.stop();
        }
    }
}
