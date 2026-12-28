package com.daypulse.logic;

import com.daypulse.model.Ingredient;
import com.daypulse.model.Recipe;
import com.daypulse.model.CityLocation;
import com.daypulse.model.DailyRecord;
import com.daypulse.abstracts.DayPulseModule;
import com.daypulse.interfaces.DigestContributor;
import com.daypulse.model.DigestSection;
import com.daypulse.model.Settings;
import com.daypulse.model.StreakState;
import com.daypulse.model.ThemeMode;
import com.daypulse.abstracts.StudyItem;
import com.daypulse.ui.CookShiftModule;
import com.daypulse.ui.MorningPulseModule;
import com.daypulse.ui.SoundPulseModule;
import com.daypulse.ui.StudyFocusModule;
import com.daypulse.ui.VeriReadModule;
import com.daypulse.model.Article;
import com.daypulse.model.HeadlineItem;
import com.daypulse.model.PlayerState;
import com.daypulse.model.Station;
import com.daypulse.io.StationVaultStore;
import com.daypulse.model.AqiCategory;
import com.daypulse.model.CommuteAdvice;
import com.daypulse.model.CommuteWindow;
import com.daypulse.model.WeatherSnapshot;
import com.daypulse.io.HtmlEscape;

import java.time.ZonedDateTime;
import java.util.List;
import java.util.Locale;

/**
 * Collects live read-only state from every DayPulse module and shell control into
 * a plain-text prompt snapshot for Gemini AI, plus a deterministic offline HTML briefing
 * built polymorphically across {@link DigestContributor}s when offline or without a key.
 */
public final class AiContextBuilder {

    public record ShellState(
            String activeWorkspaceId,
            String activeWorkspaceTitle,
            String openOverlay,
            ThemeMode activeThemeMode) {
    }

    private AiContextBuilder() {
    }

    public static String buildLiveSnapshot(AppContext context, ModuleRegistry registry) {
        return buildLiveSnapshot(context, registry, null);
    }

    public static String buildLiveSnapshot(AppContext context, ModuleRegistry registry, ShellState shellState) {
        if (context == null || registry == null) {
            return "DayPulse session context unavailable.";
        }
        Settings settings = context.getSettings();
        CityLocation city = settings.city();
        boolean use24h = settings.timeFormat().is24Hour();
        ZonedDateTime cityNow = TimeUtil.nowInZone(context.getClock(), city.zoneId());

        StringBuilder sb = new StringBuilder(2048);
        appendShellAndStreakContext(sb, context, settings, city, cityNow, use24h, shellState);

        List<DayPulseModule> modules = registry.getModules();
        for (int i = 0; i < modules.size(); i++) {
            DayPulseModule mod = modules.get(i);
            if (mod instanceof MorningPulseModule mp) {
                appendMorningPulse(sb, mp, context, settings, use24h);
            } else if (mod instanceof VeriReadModule vr) {
                appendVeriRead(sb, vr);
            } else if (mod instanceof CookShiftModule cs) {
                appendCookShift(sb, cs);
            } else if (mod instanceof StudyFocusModule sf) {
                appendStudyFocus(sb, sf);
            } else if (mod instanceof SoundPulseModule sp) {
                appendSoundPulse(sb, sp, context);
            }
        }
        return sb.toString().trim();
    }

    private static void appendShellAndStreakContext(
            StringBuilder sb,
            AppContext context,
            Settings settings,
            CityLocation city,
            ZonedDateTime cityNow,
            boolean use24h,
            ShellState shellState) {
        sb.append("[App & Shell State]\n");
        if (!settings.userName().isBlank()) {
            sb.append("User: ").append(settings.userName()).append("\n");
        }
        sb.append("City & Local Time: ").append(city.name())
                .append(" (").append(TimeUtil.formatTime(cityNow.toLocalTime(), use24h)).append(")\n");

        if (shellState != null && shellState.activeWorkspaceTitle() != null && !shellState.activeWorkspaceTitle().isBlank()) {
            sb.append("Currently Open Workspace Tab: ").append(shellState.activeWorkspaceTitle()).append("\n");
        }
        if (shellState != null && shellState.openOverlay() != null && !shellState.openOverlay().isBlank()) {
            sb.append("Currently Open Drawer/Modal: ").append(shellState.openOverlay()).append("\n");
        }
        ThemeMode activeTheme = context.resolveActiveThemeMode();
        if (shellState != null && shellState.activeThemeMode() != null) {
            activeTheme = shellState.activeThemeMode();
        }
        String reduceMotionText = "OFF";
        if (settings.reduceMotion()) {
            reduceMotionText = "ON";
        }
        String networkModeText = "Live / Cached";
        if (context.getDemoOverrides().simulateOffline()) {
            networkModeText = "Simulated Offline";
        }
        sb.append("Theme: ").append(activeTheme.name())
                .append(" (pref ").append(settings.themePreference().name()).append(")")
                .append(" | Units: ").append(settings.temperatureUnit().getSymbol())
                .append(" | Clock: ").append(settings.timeFormat().name())
                .append(" | Text Scale: ").append(settings.textScalePercent()).append("%")
                .append(" | Reduce Motion: ").append(reduceMotionText)
                .append("\n");
        sb.append("Network Mode: ").append(networkModeText)
                .append("\n\n");

        StreakState streak = context.getStreakTracker().getStreakState();
        DailyRecord today = context.getStreakTracker().getTodayRecord();
        String viewedPulseText = "No";
        if (today.viewedPulse()) {
            viewedPulseText = "Yes";
        }
        sb.append("[Daily Streak & Activity Today]\n");
        sb.append("Streak: ").append(streak.currentStreak()).append(" day(s) (best: ")
                .append(streak.longestStreak()).append(" day(s))\n");
        sb.append("Counts Today: Morning Pulse viewed=").append(viewedPulseText)
                .append(" | Study Tasks Done=").append(today.tasksCompleted())
                .append(" | Focus=").append(today.focusSessionsCompleted()).append(" sprint(s), ")
                .append(today.focusMinutes()).append(" min")
                .append(" | Articles Read=").append(today.articlesRead())
                .append(" | Recipes Scaled=").append(today.recipesScaled())
                .append(" | Radio Listening=").append(today.listeningSeconds() / 60L).append(" min");
        if (!today.topStationName().isBlank()) {
            sb.append(" (Top: ").append(today.topStationName()).append(")");
        }
        sb.append("\n\n");
    }

    private static void appendMorningPulse(
            StringBuilder sb,
            MorningPulseModule mp,
            AppContext context,
            Settings settings,
            boolean use24h) {
        sb.append("[Morning Pulse]\n");
        WeatherSnapshot snap = mp.getLatestEffectiveSnapshot();
        if (snap == null) {
            snap = context.getLatestWeatherSnapshot();
        }
        if (snap == null) {
            sb.append("Weather not loaded yet.\n\n");
            return;
        }
        AqiCategory aqi = snap.aqiCategory();
        sb.append("Condition: ").append(snap.currentCondition().getLabel())
                .append(" | Temp: ").append(formatTemp(settings.temperatureUnit(), snap.currentTempCelsius()))
                .append(" | Cloud: ").append(snap.currentCloudCover()).append("%")
                .append(" | UV: ").append(String.format(Locale.ROOT, "%.1f", snap.currentUv()))
                .append(" | Peak Next-12h Rain: ").append(snap.peakNext12hRainProbability()).append("%\n");
        sb.append("Air Quality: US AQI ").append(snap.currentUsAqi()).append(" (").append(aqi.getLabel()).append(")")
                .append(" | PM2.5: ").append(String.format(Locale.ROOT, "%.1f ug/m3", snap.currentPm25()))
                .append(" | Sunrise: ").append(TimeUtil.formatTime(snap.sunrise(), use24h))
                .append(" | Sunset: ").append(TimeUtil.formatTime(snap.sunset(), use24h)).append("\n");
        sb.append("Comfort Range Setting: ").append(formatTemp(settings.temperatureUnit(), settings.comfortMinC()))
                .append(" to ").append(formatTemp(settings.temperatureUnit(), settings.comfortMaxC())).append("\n");

        CommuteAdvice advice = mp.getLatestAdvice();
        if (advice != null && advice.bestWindow() != null) {
            CommuteWindow best = advice.bestWindow();
            sb.append("Best Outdoor Window: ")
                    .append(TimeUtil.formatTime(best.start().toLocalTime(), use24h))
                    .append(" - ")
                    .append(TimeUtil.formatTime(best.end().toLocalTime(), use24h))
                    .append(" (avg ").append(formatTemp(settings.temperatureUnit(), best.avgTempCelsius()))
                    .append(", AQI ").append(best.maxUsAqi()).append(")");
            if (advice.summaryReason() != null && !advice.summaryReason().isBlank()) {
                sb.append(" — ").append(advice.summaryReason());
            }
            sb.append("\n");
            if (advice.gearAdvice() != null && !advice.gearAdvice().isEmpty()) {
                sb.append("Recommended Gear: ").append(String.join(", ", advice.gearAdvice())).append("\n");
            }
        }
        sb.append("\n");
    }

    private static void appendVeriRead(StringBuilder sb, VeriReadModule vr) {
        sb.append("[VeriRead]\n");
        sb.append("Feed Filter: ").append(vr.getSelectedFeedName())
                .append(" | Tab: ").append(vr.getActiveInspectorTabLabel())
                .append(" | Font Size: ").append(vr.getReaderFontSizePx()).append("px")
                .append(" | RSVP Reader: ").append(vr.getRsvpStatusSummary()).append("\n");

        List<HeadlineItem> headlines = vr.getHeadlineItems();
        if (!headlines.isEmpty()) {
            sb.append("Top Headlines In View:\n");
            int limit = Math.min(5, headlines.size());
            for (int i = 0; i < limit; i++) {
                HeadlineItem h = headlines.get(i);
                sb.append("  ").append(i + 1).append(". ").append(h.title());
                if (h.sourceName() != null && !h.sourceName().isBlank()) {
                    sb.append(" [").append(h.sourceName()).append("]");
                }
                sb.append("\n");
            }
        }

        Article article = vr.getActiveArticle();
        if (article != null && !article.title().isBlank()) {
            sb.append("Active Article: ").append(article.title());
            if (article.sourceName() != null && !article.sourceName().isBlank()) {
                sb.append(" (Source: ").append(article.sourceName()).append(")");
            }
            sb.append(" | ~").append(article.estimatedMinutesToRead()).append(" min read (")
                    .append(article.wordCount()).append(" words)\n");
            String body = "";
            if (article.cleanText() != null) {
                body = article.cleanText().trim();
            }
            if (!body.isEmpty()) {
                int len = Math.min(600, body.length());
                sb.append("Article Excerpt: ").append(body.substring(0, len));
                if (body.length() > len) {
                    sb.append("...");
                }
                sb.append("\n");
            }
        } else {
            sb.append("No active article selected yet.\n");
        }
        sb.append("\n");
    }

    private static void appendCookShift(StringBuilder sb, CookShiftModule cs) {
        sb.append("[CookShift]\n");
        String unitsText = "Imperial";
        if (cs.isMetricUnits()) {
            unitsText = "Metric";
        }
        sb.append("Active Tab: ").append(cs.getActiveTabTitle())
                .append(" | Units: ").append(unitsText)
                .append(" | Step Temperatures: Celsius\n");

        Recipe recipe = cs.getActiveRecipe();
        if (recipe == null) {
            sb.append("No recipe loaded.\n\n");
            return;
        }
        sb.append("Active Recipe: ").append(recipe.title())
                .append(" (Category: ").append(recipe.category())
                .append(", Servings: ").append(recipe.servings())
                .append(", Total Time: ").append(recipe.totalMinutes()).append(" min)\n");

        List<Ingredient> ingredients = recipe.ingredients();
        int ingLimit = Math.min(16, ingredients.size());
        if (ingLimit > 0) {
            sb.append("Scaled Ingredients: ");
            for (int i = 0; i < ingLimit; i++) {
                if (i > 0) {
                    sb.append("; ");
                }
                sb.append(ingredients.get(i).displayText());
            }
            sb.append("\n");
        }

        List<String> steps = cs.getFormattedCelsiusSteps();
        int stepLimit = Math.min(6, steps.size());
        if (stepLimit > 0) {
            sb.append("Cooking Steps (Celsius):\n");
            for (int i = 0; i < stepLimit; i++) {
                sb.append("  ").append(steps.get(i)).append("\n");
            }
        }

        NutritionService.RecipeNutritionSummary nutrition = cs.getLatestNutrition();
        if (nutrition != null) {
            sb.append(String.format(Locale.ROOT,
                    "Estimated Nutrition (Per Serving): %.0f kcal | Protein %.1fg | Carbs %.1fg | Fat %.1fg | Fiber %.1fg (%d/%d ingredients matched)\n",
                    nutrition.perServingKcal(), nutrition.perServingProteinG(),
                    nutrition.perServingCarbsG(), nutrition.perServingFatG(),
                    nutrition.perServingFiberG(), nutrition.matchedCount(), nutrition.totalCount()));
        }
        sb.append("\n");
    }

    private static void appendStudyFocus(StringBuilder sb, StudyFocusModule sf) {
        sb.append("[Study & Focus Planner]\n");
        StudyItem activeTask = sf.getActiveFocusTask();
        if (activeTask != null) {
            sb.append("Focused Task: ").append(activeTask.getTitle())
                    .append(" [").append(activeTask.getCategoryLabel()).append(" | ")
                    .append(activeTask.getCompletedSprints()).append("/").append(activeTask.getTargetSprints())
                    .append(" sprints]\n");
        } else {
            sb.append("Focused Task: None selected (free sprint mode)\n");
        }
        String focusRadioText = "OFF";
        if (sf.isPlayFocusMusicEnabled()) {
            focusRadioText = "ON";
        }
        sb.append("Deep Focus Timer: ").append(sf.getFocusTimerSummary())
                .append(" | Done: ").append(sf.getCompletedTaskCount())
                .append(" | Pending: ").append(sf.getPendingTaskCount())
                .append(" | Sprints Today: ").append(sf.getCompletedSprintsToday())
                .append(" | Focus Minutes Today: ").append(sf.getFocusMinutesToday()).append(" min")
                .append(" | Focus Radio Auto-Start: ").append(focusRadioText)
                .append("\n");

        List<StudyItem> tasks = sf.getTodayTasks();
        int limit = Math.min(12, tasks.size());
        if (limit > 0) {
            sb.append("Task Queue:\n");
            for (int i = 0; i < limit; i++) {
                StudyItem item = tasks.get(i);
                String statusTag = "[Pending] ";
                if (item.isDone()) {
                    statusTag = "[Done] ";
                }
                sb.append("  ").append(i + 1).append(". ")
                        .append(statusTag)
                        .append(item.getTitle())
                        .append(" (").append(item.getCategoryLabel())
                        .append(", ").append(item.getPriority().getLabel())
                        .append(", ").append(item.getCompletedSprints()).append("/").append(item.getTargetSprints()).append(" spr");
                if (!item.getSourceModule().isBlank()) {
                    sb.append(", from ").append(item.getSourceModule());
                }
                sb.append(")\n");
            }
        }
        sb.append("\n");
    }

    private static void appendSoundPulse(StringBuilder sb, SoundPulseModule sp, AppContext context) {
        sb.append("[SoundPulse Radio]\n");
        PlayerEngine engine = context.getPlayerEngine();
        PlayerState state = engine.getState();
        Station st = engine.getCurrentStation();
        SleepTimer sleep = engine.getSleepTimer();
        Equalizer eq = engine.getEqualizer();

        String muteText = "";
        if (engine.isMuted()) {
            muteText = " (Muted)";
        }
        String eqText = "OFF";
        if (eq.isEnabled()) {
            eqText = eq.getPreset().name();
        }
        sb.append("Playback State: ").append(state.name())
                .append(" | Volume: ").append(Math.round(engine.getVolume() * 100.0)).append("%")
                .append(muteText)
                .append(" | Visualizer: ").append(sp.getActiveVisualizerName())
                .append(" | Directory Tab: ").append(sp.getActiveDirectoryName())
                .append(" | EQ: ").append(eqText)
                .append("\n");
        if (sleep.isActive()) {
            long remSec = sleep.remainingSeconds();
            sb.append("Sleep Timer Remaining: ")
                    .append(String.format(Locale.ROOT, "%02d:%02d", remSec / 60L, remSec % 60L))
                    .append("\n");
        }

        if (st != null) {
            sb.append("Current Station: ").append(st.name())
                    .append(" (").append(st.country()).append(" | ")
                    .append(st.codec()).append(" ").append(st.bitrate()).append(" kbps)\n");
            if (!st.tags().isBlank()) {
                sb.append("Station Tags: ").append(st.tags()).append("\n");
            }
            String streamTitle = engine.getStreamTitle();
            if (streamTitle != null && !streamTitle.isBlank()) {
                sb.append("Stream Track Metadata: ").append(streamTitle).append("\n");
            }
        } else {
            sb.append("Current Station: None tuned yet\n");
        }

        StationVaultStore store = context.getStationVaultStore();
        List<Station> favs = store.getFavorites();
        if (!favs.isEmpty()) {
            sb.append("Saved Favorites (").append(favs.size()).append("): ");
            int favLimit = Math.min(6, favs.size());
            for (int i = 0; i < favLimit; i++) {
                if (i > 0) {
                    sb.append(", ");
                }
                sb.append(favs.get(i).name());
            }
            sb.append("\n");
        }

        List<Station> presets = store.getPresets();
        boolean hasPreset = false;
        StringBuilder presetStr = new StringBuilder();
        for (int i = 0; i < presets.size(); i++) {
            Station p = presets.get(i);
            if (p != null) {
                if (hasPreset) {
                    presetStr.append(", ");
                }
                presetStr.append("P").append(i + 1).append(": ").append(p.name());
                hasPreset = true;
            }
        }
        if (hasPreset) {
            sb.append("Quick Presets: ").append(presetStr).append("\n");
        }
        sb.append("\n");
    }

    private static String formatTemp(com.daypulse.model.TemperatureUnit unit, double celsius) {
        return Math.round(unit.formatValue(celsius)) + unit.getSymbol();
    }

    /**
     * Generates a clean HTML briefing from DayPulse's {@link DigestContributor} modules
     * using plain loops whenever live Gemini requests cannot run.
     */
    public static String buildOfflineSummaryHtml(
            AppContext context,
            ModuleRegistry registry,
            String reason) {
        StringBuilder html = new StringBuilder(1024);
        html.append("<h4>DayPulse Offline Briefing</h4>");
        if (reason != null && !reason.trim().isEmpty()) {
            html.append("<p><em>").append(HtmlEscape.escape(reason.trim())).append("</em></p>");
        }

        if (registry == null) {
            html.append("<p>No workspace summary available yet.</p>");
            return html.toString();
        }

        List<DayPulseModule> modules = registry.getModules();
        DigestContributor[] contributors = new DigestContributor[modules.size()];
        for (int i = 0; i < modules.size(); i++) {
            contributors[i] = modules.get(i);
        }

        html.append("<ul>");
        for (int i = 0; i < contributors.length; i++) {
            DigestSection section = contributors[i].toDigestSection();
            if (section == null) {
                continue;
            }
            html.append("<li><strong>")
                    .append(HtmlEscape.escape(section.title()))
                    .append(":</strong> ")
                    .append(HtmlEscape.escape(section.plainSummary()))
                    .append("</li>");
        }
        html.append("</ul>");

        if (context != null) {
            StreakState streak = context.getStreakTracker().getStreakState();
            DailyRecord today = context.getStreakTracker().getTodayRecord();
            html.append("<p><strong>Streak:</strong> ")
                    .append(streak.currentStreak())
                    .append(" day(s) &middot; <strong>Focus today:</strong> ")
                    .append(today.focusMinutes())
                    .append(" min &middot; <strong>City:</strong> ")
                    .append(HtmlEscape.escape(context.getSettings().city().name()))
                    .append("</p>");
        }
        return html.toString();
    }
}
