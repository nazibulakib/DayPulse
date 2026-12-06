package com.daypulse.ui.controls;

import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;

/**
 * Unified empty, loading, and error presentation container shared across all DayPulse workspaces.
 */
public class StateBanner extends HBox {

    public enum Kind {
        EMPTY("state-banner-empty"),
        LOADING("state-banner-loading"),
        ERROR("state-banner-error");

        private final String styleClass;

        Kind(String styleClass) {
            this.styleClass = styleClass;
        }

        public String styleClass() {
            return styleClass;
        }
    }

    private final StackPane leadingSlot = new StackPane();
    private final Label titleLabel = new Label();
    private final Label detailLabel = new Label();
    private final Button actionButton = new Button();

    public StateBanner(Kind kind, String title, String detail) {
        this(kind, title, detail, null, null, ModernSlider.AccentTone.BLUE);
    }

    public StateBanner(
            Kind kind,
            String title,
            String detail,
            String actionText,
            Runnable onAction,
            ModernSlider.AccentTone tone) {
        super(12);
        getStyleClass().addAll("state-banner", "elevation-1", (kind == null ? Kind.EMPTY : kind).styleClass());
        setAlignment(Pos.CENTER_LEFT);
        setPadding(new Insets(12, 14, 12, 14));

        leadingSlot.setMinSize(28, 28);
        leadingSlot.setPrefSize(28, 28);
        leadingSlot.setMaxSize(28, 28);
        leadingSlot.getStyleClass().add("state-banner-leading");

        titleLabel.getStyleClass().addAll("type-13", "type-semibold", "dp-text");
        titleLabel.setWrapText(true);
        detailLabel.getStyleClass().addAll("type-12", "text-muted");
        detailLabel.setWrapText(true);

        VBox textCol = new VBox(2, titleLabel, detailLabel);
        textCol.setAlignment(Pos.CENTER_LEFT);
        HBox.setHgrow(textCol, Priority.ALWAYS);

        actionButton.getStyleClass().addAll("dp-secondary-btn", "type-12");
        actionButton.setMinWidth(USE_PREF_SIZE);

        getChildren().addAll(leadingSlot, textCol, actionButton);
        configure(kind, title, detail, actionText, onAction, tone);
    }

    /**
     * Compact centered wrapper suitable for {@link javafx.scene.control.ListView#setPlaceholder(Node)}.
     */
    public static StackPane placeholder(String message) {
        StateBanner banner = new StateBanner(Kind.EMPTY, null, message);
        banner.setMaxSize(340, USE_PREF_SIZE);
        StackPane wrap = new StackPane(banner);
        wrap.setPadding(new Insets(16));
        return wrap;
    }

    public void configure(
            Kind kind,
            String title,
            String detail,
            String actionText,
            Runnable onAction,
            ModernSlider.AccentTone tone) {
        Kind resolved = kind == null ? Kind.EMPTY : kind;
        getStyleClass().removeAll("state-banner-empty", "state-banner-loading", "state-banner-error");
        getStyleClass().add(resolved.styleClass());

        Node leading;
        if (resolved == Kind.LOADING) {
            ProgressRing ring = new ProgressRing(22);
            ring.setStrokeWidth(2.4);
            ring.setAccentTone(tone == null ? ModernSlider.AccentTone.BLUE : tone);
            ring.setProgress(-1);
            leading = ring;
        } else if (resolved == Kind.ERROR) {
            leading = SvgIcons.sized(SvgIcons.Icon.ALERT_TRIANGLE, 16);
        } else {
            leading = SvgIcons.sized(SvgIcons.Icon.SPARKLES, 16);
        }
        leadingSlot.getChildren().setAll(leading);

        boolean hasTitle = title != null && !title.isBlank();
        titleLabel.setText(hasTitle ? title : "");
        titleLabel.setVisible(hasTitle);
        titleLabel.setManaged(hasTitle);

        boolean hasDetail = detail != null && !detail.isBlank();
        detailLabel.setText(hasDetail ? detail : "");
        detailLabel.setVisible(hasDetail);
        detailLabel.setManaged(hasDetail);

        boolean hasAction = actionText != null && !actionText.isBlank() && onAction != null;
        actionButton.setText(hasAction ? actionText : "");
        actionButton.setVisible(hasAction);
        actionButton.setManaged(hasAction);
        actionButton.setOnAction(hasAction ? e -> onAction.run() : null);
    }
}
