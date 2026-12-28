package com.daypulse.logic;

import com.daypulse.io.Vault;
import com.daypulse.exception.VaultException;

import java.time.Clock;
import java.time.LocalDate;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;
import com.daypulse.interfaces.DayPulseEvent;
import com.daypulse.model.DailyRecord;
import com.daypulse.model.StreakState;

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
        eventBus.subscribe(DayPulseEvent.PulseViewed.class, new java.util.function.Consumer<DayPulseEvent.PulseViewed>() {
            @Override
            public void accept(DayPulseEvent.PulseViewed e) {
                rolloverIfNeeded();
                applyUpdatedRecord(todayRecord.withViewedPulse());
            }
        });
        eventBus.subscribe(DayPulseEvent.StudyTaskCompleted.class, new java.util.function.Consumer<DayPulseEvent.StudyTaskCompleted>() {
            @Override
            public void accept(DayPulseEvent.StudyTaskCompleted e) {
                rolloverIfNeeded();
                applyUpdatedRecord(todayRecord.withTaskCompleted());
            }
        });
        eventBus.subscribe(DayPulseEvent.ArticleRead.class, new java.util.function.Consumer<DayPulseEvent.ArticleRead>() {
            @Override
            public void accept(DayPulseEvent.ArticleRead e) {
                rolloverIfNeeded();
                applyUpdatedRecord(todayRecord.withArticleRead());
            }
        });
        eventBus.subscribe(DayPulseEvent.FocusSessionCompleted.class, new java.util.function.Consumer<DayPulseEvent.FocusSessionCompleted>() {
            @Override
            public void accept(DayPulseEvent.FocusSessionCompleted e) {
                rolloverIfNeeded();
                applyUpdatedRecord(todayRecord.withFocusCompleted(e.durationMinutes()));
            }
        });
        eventBus.subscribe(DayPulseEvent.RecipeScaled.class, new java.util.function.Consumer<DayPulseEvent.RecipeScaled>() {
            @Override
            public void accept(DayPulseEvent.RecipeScaled e) {
                rolloverIfNeeded();
                applyUpdatedRecord(todayRecord.withRecipeScaled());
            }
        });
        eventBus.subscribe(DayPulseEvent.StationTuned.class, new java.util.function.Consumer<DayPulseEvent.StationTuned>() {
            @Override
            public void accept(DayPulseEvent.StationTuned e) {
                rolloverIfNeeded();
                applyUpdatedRecord(todayRecord.withStationTuned(e.station().name()));
            }
        });
        eventBus.subscribe(DayPulseEvent.ListeningLogged.class, new java.util.function.Consumer<DayPulseEvent.ListeningLogged>() {
            @Override
            public void accept(DayPulseEvent.ListeningLogged e) {
                rolloverIfNeeded();
                applyUpdatedRecord(todayRecord.withListeningSecondsAdded(e.secondsAdded(), e.sourceLabel()));
            }
        });
    }

    private synchronized void applyUpdatedRecord(DailyRecord updated) {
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
        int nextCurrent = 1;
        if (last != null && last.equals(today.minusDays(1))) {
            nextCurrent = state.currentStreak() + 1;
        }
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
