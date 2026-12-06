package com.daypulse.core;

import com.daypulse.data.Vault;
import com.daypulse.util.TimeUtil;
import com.daypulse.util.VaultException;

import java.time.Clock;
import java.time.LocalDate;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Subscribes to {@link AppEventBus} activity events, updates today's {@link DailyRecord},
 * and maintains consecutive-day {@link StreakState} inside the local {@link Vault}.
 */
public class StreakTracker {

    private static final Logger LOG = Logger.getLogger(StreakTracker.class.getName());

    private final Vault vault;
    private final AppEventBus eventBus;
    private final Clock clock;
    private final Supplier<String> zoneIdSupplier;

    private StreakState streakState;
    private DailyRecord todayRecord;

    public StreakTracker(Vault vault, AppEventBus eventBus, Clock clock, Supplier<String> zoneIdSupplier) {
        this.vault = vault;
        this.eventBus = eventBus;
        this.clock = clock;
        this.zoneIdSupplier = zoneIdSupplier;

        LocalDate today = currentCityDate();
        this.streakState = normalizeForToday(vault.loadStreakState(), today);
        this.todayRecord = vault.loadDailyRecord(today);

        subscribeToEvents();
    }

    public synchronized StreakState getStreakState() {
        rolloverIfNeeded();
        return streakState;
    }

    public synchronized DailyRecord getTodayRecord() {
        rolloverIfNeeded();
        return todayRecord;
    }

    private void subscribeToEvents() {
        eventBus.subscribe(DayPulseEvent.PulseViewed.class, e -> applyAction(DailyRecord::withViewedPulse));
        eventBus.subscribe(DayPulseEvent.DrinkLogged.class, e -> applyAction(DailyRecord::withDrinkLogged));
        eventBus.subscribe(DayPulseEvent.ArticleRead.class, e -> applyAction(DailyRecord::withArticleRead));
        eventBus.subscribe(DayPulseEvent.FocusSessionCompleted.class,
                e -> applyAction(r -> r.withFocusCompleted(e.durationMinutes())));
        eventBus.subscribe(DayPulseEvent.RecipeScaled.class, e -> applyAction(DailyRecord::withRecipeScaled));
        eventBus.subscribe(DayPulseEvent.StationTuned.class,
                e -> applyAction(r -> r.withStationTuned(e.station().name())));
        eventBus.subscribe(DayPulseEvent.ListeningLogged.class,
                e -> applyAction(r -> r.withListeningSecondsAdded(e.secondsAdded(), e.sourceLabel())));
    }

    private synchronized void applyAction(java.util.function.UnaryOperator<DailyRecord> updater) {
        rolloverIfNeeded();
        DailyRecord updated = updater.apply(todayRecord);
        todayRecord = updated;

        if (updated.countsForStreak()) {
            streakState = advanceStreak(streakState, updated.date());
        }
        persistAndNotify();
    }

    private void rolloverIfNeeded() {
        LocalDate today = currentCityDate();
        if (!today.equals(todayRecord.date())) {
            todayRecord = vault.loadDailyRecord(today);
            streakState = normalizeForToday(streakState, today);
        }
    }

    private LocalDate currentCityDate() {
        return TimeUtil.todayInZone(clock, zoneIdSupplier.get());
    }

    static StreakState normalizeForToday(StreakState state, LocalDate today) {
        if (state.lastActiveDate() == null) {
            return state;
        }
        LocalDate yesterday = today.minusDays(1);
        if (state.lastActiveDate().isBefore(yesterday)) {
            return new StreakState(0, state.longestStreak(), state.lastActiveDate());
        }
        return state;
    }

    static StreakState advanceStreak(StreakState state, LocalDate today) {
        LocalDate last = state.lastActiveDate();
        if (today.equals(last)) {
            int current = Math.max(1, state.currentStreak());
            return new StreakState(current, Math.max(state.longestStreak(), current), today);
        }
        int nextCurrent = (last != null && last.equals(today.minusDays(1)))
                ? state.currentStreak() + 1
                : 1;
        int nextLongest = Math.max(state.longestStreak(), nextCurrent);
        return new StreakState(nextCurrent, nextLongest, today);
    }

    private void persistAndNotify() {
        try {
            vault.saveDailyRecord(todayRecord);
            vault.saveStreakState(streakState);
        } catch (VaultException ex) {
            LOG.log(Level.WARNING, "Failed persisting daily/streak state", ex);
        }
        eventBus.publish(new DayPulseEvent.StreakUpdated(clock.instant(), streakState, todayRecord));
    }
}
