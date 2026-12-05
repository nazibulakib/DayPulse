package com.daypulse.module;

import com.daypulse.app.AppContext;
import com.daypulse.core.DayPulseModule;
import com.daypulse.core.MotionSettings;
import com.daypulse.ui.EmptyWorkspaceCard;
import com.daypulse.ui.Icons;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.layout.StackPane;

import java.util.List;

/**
 * VeriRead workspace: clean RSS feeds, article extraction, writing-style signals, and RSVP reader.
 */
public class VeriReadModule extends DayPulseModule {

    private final MotionSettings motionSettings;
    private EmptyWorkspaceCard card;

    public VeriReadModule(AppContext context) {
        super(
                "veriread",
                "VeriRead",
                "Distraction-free articles, language signals, and RSVP reader",
                "chip-blue");
        this.motionSettings = context.getMotionSettings();
    }

    @Override
    public Node createIcon() {
        return Icons.articleRead();
    }

    @Override
    protected Node buildView() {
        card = new EmptyWorkspaceCard(
                "VeriRead",
                getAccentClass(),
                "Focused reading with writing-style X-Ray",
                "Reads curated RSS feeds or pasted article URLs, extracts clean text, analyzes five writing-style signal axes, and offers a calibrated RSVP speed reader.",
                "Phase 7",
                List.of(
                        "Configurable RSS feeds + Jsoup / JSON-LD clean article extraction",
                        "5-axis writing-style signal radar (non-judgmental style signals only)",
                        "Wikipedia context cards and AnimationTimer-driven 200-600 WPM RSVP reader"
                ));
        StackPane wrapper = new StackPane(card);
        wrapper.setAlignment(Pos.CENTER);
        return wrapper;
    }

    @Override
    public void onShow() {
        if (card != null) {
            card.startSkeletons(motionSettings.isReduceMotion());
        }
    }

    @Override
    public void onHide() {
        if (card != null) {
            card.stopSkeletons();
        }
    }
}
