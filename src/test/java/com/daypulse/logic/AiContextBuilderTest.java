package com.daypulse.logic;

import com.daypulse.interfaces.DayPulseEvent;
import com.daypulse.model.ThemeMode;
import com.daypulse.ui.CookShiftModule;
import com.daypulse.ui.MorningPulseModule;
import com.daypulse.ui.SoundPulseModule;
import com.daypulse.ui.StudyFocusModule;
import com.daypulse.ui.VeriReadModule;
import com.daypulse.fetcher.FakeHttpGateway;
import com.daypulse.io.JsonStore;
import com.daypulse.io.Vault;
import javafx.application.Platform;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class AiContextBuilderTest {

    @TempDir
    Path tempDir;

    @BeforeAll
    static void initFx() {
        try {
            Platform.startup(() -> {});
        } catch (IllegalStateException ignored) {
            // Already started by another test class.
        }
    }

    @Test
    void buildLiveSnapshotIncludesAllFiveModulesShellStateAndStreak() {
        Clock clock = Clock.fixed(Instant.parse("2026-12-16T07:00:00Z"), ZoneOffset.UTC);
        Vault vault = new Vault(tempDir, new JsonStore(), clock);
        AppEventBus bus = new AppEventBus();
        AppContext ctx = new AppContext(clock, vault, new JsonStore(), bus, new FakeHttpGateway());
        try {
            bus.publish(new DayPulseEvent.StudyTaskCompleted(clock.instant(), "CSE215 Lab", "Lab / Coding"));
            bus.publish(new DayPulseEvent.FocusSessionCompleted(clock.instant(), 25, "CSE215 Lab"));

            StudyFocusModule focus = new StudyFocusModule(ctx);
            ModuleRegistry registry = new ModuleRegistry(List.of(
                    new MorningPulseModule(ctx),
                    new VeriReadModule(ctx),
                    new CookShiftModule(ctx),
                    focus,
                    new SoundPulseModule(ctx)
            ));
            focus.setModuleRegistry(registry);

            AiContextBuilder.ShellState shell = new AiContextBuilder.ShellState(
                    "focus", "Study & Focus", "DayPulse AI Drawer", ThemeMode.DARK);
            String snapshot = AiContextBuilder.buildLiveSnapshot(ctx, registry, shell);

            assertTrue(snapshot.contains("[App & Shell State]"));
            assertTrue(snapshot.contains("Currently Open Workspace Tab: Study & Focus"));
            assertTrue(snapshot.contains("Theme: DARK"));
            assertTrue(snapshot.contains("[Daily Streak & Activity Today]"));
            assertTrue(snapshot.contains("Study Tasks Done=1"));
            assertTrue(snapshot.contains("[Morning Pulse]"));
            assertTrue(snapshot.contains("[VeriRead]"));
            assertTrue(snapshot.contains("[CookShift]"));
            assertTrue(snapshot.contains("[Study & Focus Planner]"));
            assertTrue(snapshot.contains("[SoundPulse Radio]"));
            assertFalse(snapshot.toLowerCase().contains("caffeine"));

            String offlineHtml = AiContextBuilder.buildOfflineSummaryHtml(ctx, registry, "Offline check");
            assertTrue(offlineHtml.contains("Morning Pulse"));
            assertTrue(offlineHtml.contains("Study &amp; Focus"));
            assertTrue(offlineHtml.contains("SoundPulse Radio"));
        } finally {
            ctx.getPlayerEngine().shutdown();
        }
    }
}
