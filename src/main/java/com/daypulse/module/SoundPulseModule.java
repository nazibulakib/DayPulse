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
 * SoundPulse workspace: local library, internet radio, Jamendo CC tracks, EQ, and visualizer.
 */
public class SoundPulseModule extends DayPulseModule {

    private final MotionSettings motionSettings;
    private EmptyWorkspaceCard card;

    public SoundPulseModule(AppContext context) {
        super(
                "soundpulse",
                "SoundPulse",
                "Local music, live radio, Creative Commons streams, EQ, and visualizer",
                "chip-rose");
        this.motionSettings = context.getMotionSettings();
    }

    @Override
    public Node createIcon() {
        return Icons.soundBars();
    }

    @Override
    protected Node buildView() {
        card = new EmptyWorkspaceCard(
                "SoundPulse",
                getAccentClass(),
                "Ambient listening across local & live sources",
                "Streams your local audio folders, Radio Browser stations, and Creative Commons Jamendo tracks with a 10-band equalizer, queue, and 3-style spectrum visualizer.",
                "Phases 4-5",
                List.of(
                        "Local recursive library scanner + live Radio Browser + optional Jamendo CC catalog",
                        "10-band AudioEqualizer presets, Up Next queue, playlists, and M3U import/export",
                        "Bars, Circular ring, and Waveform Canvas visualizers with art color extraction"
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
