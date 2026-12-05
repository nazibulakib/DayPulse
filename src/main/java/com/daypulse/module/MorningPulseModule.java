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
 * Morning Pulse workspace: weather, air quality, commute windows, and Living Sky.
 */
public class MorningPulseModule extends DayPulseModule {

    private final MotionSettings motionSettings;
    private EmptyWorkspaceCard card;

    public MorningPulseModule(AppContext context) {
        super(
                "morning-pulse",
                "Morning Pulse",
                "Weather, air quality, and best outdoor windows",
                "chip-amber");
        this.motionSettings = context.getMotionSettings();
    }

    @Override
    public Node createIcon() {
        return Icons.sunPulse();
    }

    @Override
    protected Node buildView() {
        card = new EmptyWorkspaceCard(
                "Morning Pulse",
                getAccentClass(),
                "Calm atmospheric forecast & commute timing",
                "Displays live temperature, UV, PM2.5 / US AQI, a 24-hour strip chart, and a smart outdoor window advisor driven by your city's real sun cycle.",
                "Phase 2",
                List.of(
                        "Open-Meteo geocoding, weather, and air-quality feeds with TTL caching",
                        "CommuteAdvisor best 60+ minute window + gear recommendations",
                        "Full Living Sky canvas with sun/moon arc, clouds, rain, amber haze, and stars"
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
