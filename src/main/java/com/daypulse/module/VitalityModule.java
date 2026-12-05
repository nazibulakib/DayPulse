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
 * Vitality & Focus workspace: caffeine half-life decay curve and breathing focus ring.
 */
public class VitalityModule extends DayPulseModule {

    private final MotionSettings motionSettings;
    private EmptyWorkspaceCard card;

    public VitalityModule(AppContext context) {
        super(
                "vitality",
                "Vitality & Focus",
                "Caffeine decay curve, sleep-safety preview, and deep focus sprints",
                "chip-violet");
        this.motionSettings = context.getMotionSettings();
    }

    @Override
    public Node createIcon() {
        return Icons.vitalityFocus();
    }

    @Override
    protected Node buildView() {
        card = new EmptyWorkspaceCard(
                "Vitality & Focus",
                getAccentClass(),
                "Steady energy & unhurried focus sprints",
                "Visualizes your estimated 24-hour caffeine curve against bedtime and daylight hours alongside a breathing 25/50-minute focus sprint ring.",
                "Phase 3",
                List.of(
                        "Editable beverage catalog with half-life decay model and ghost 'what-if' preview",
                        "Daylight band anchored to the selected city's real sunrise and sunset",
                        "Breathing focus timer ring respecting Reduce Motion"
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
