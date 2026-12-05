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
 * CookShift workspace: recipe lookup/scraping, scaling, air-fryer converter, and kitchen timeline.
 */
public class CookShiftModule extends DayPulseModule {

    private final MotionSettings motionSettings;
    private EmptyWorkspaceCard card;

    public CookShiftModule(AppContext context) {
        super(
                "cookshift",
                "CookShift",
                "Recipe scaling, conversions, nutrition estimates, and multi-dish timing",
                "chip-mint");
        this.motionSettings = context.getMotionSettings();
    }

    @Override
    public Node createIcon() {
        return Icons.cookingFlame();
    }

    @Override
    protected Node buildView() {
        card = new EmptyWorkspaceCard(
                "CookShift",
                getAccentClass(),
                "Calm kitchen scaling & synchronized timing",
                "Normalizes TheMealDB and schema.org recipes into structured ingredients, converts oven steps to air-fryer settings, and aligns multi-dish finish times.",
                "Phase 6",
                List.of(
                        "TheMealDB search + schema.org JSON-LD recipe scraper",
                        "Fraction-friendly serving scaler (1-12), ingredient substituter, and macro estimates",
                        "Multi-lane Kitchen Timeline canvas with synchronized finish alerts"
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
