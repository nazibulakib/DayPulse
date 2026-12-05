package com.daypulse.vitality;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;

/**
 * First-order exponential decay model for caffeine levels:
 * <pre>
 * C(t) = sum_i dose_i * 0.5 ^ ((t - t_dose_i) / halfLifeHours)
 * </pre>
 * Simplified as instant absorption at {@code consumedAt}; individual metabolism varies widely.
 */
public class CaffeineModel {

    public static final double DEFAULT_HALF_LIFE_HOURS = 5.0;
    public static final double DEFAULT_SLEEP_THRESHOLD_MG = 50.0;
    public static final double DAILY_GUIDELINE_MG = 400.0;

    public record CurvePoint(LocalDateTime time, double baseMg, double withWhatIfMg) {
    }

    /**
     * Computes residual caffeine (mg) at {@code queryTime} across all logged drinks
     * consumed at or before {@code queryTime}.
     */
    public double concentrationAt(List<DrinkLog> logs, LocalDateTime queryTime, double halfLifeHours) {
        if (logs == null || logs.isEmpty() || queryTime == null) {
            return 0.0;
        }
        double safeHalfLife = Math.max(1.0, halfLifeHours);
        double total = 0.0;
        for (DrinkLog log : logs) {
            if (log == null || log.consumedAt() == null || log.caffeineMg() <= 0.0) {
                continue;
            }
            if (queryTime.isBefore(log.consumedAt())) {
                continue;
            }
            double elapsedHours = Duration.between(log.consumedAt(), queryTime).toSeconds() / 3600.0;
            total += log.caffeineMg() * Math.pow(0.5, elapsedHours / safeHalfLife);
        }
        return total;
    }

    /**
     * Computes residual caffeine at {@code queryTime} including an optional hypothetical drink.
     */
    public double concentrationWithHypothetical(
            List<DrinkLog> logs,
            DrinkLog hypothetical,
            LocalDateTime queryTime,
            double halfLifeHours) {
        double base = concentrationAt(logs, queryTime, halfLifeHours);
        if (hypothetical == null) {
            return base;
        }
        return base + concentrationAt(List.of(hypothetical), queryTime, halfLifeHours);
    }

    /**
     * Samples the 24-hour curve starting at {@code dayStart} (typically 00:00 today)
     * in 15-minute increments for smooth Canvas rendering.
     */
    public List<CurvePoint> sample24Hours(
            List<DrinkLog> logs,
            DrinkLog hypothetical,
            LocalDateTime dayStart,
            double halfLifeHours) {
        int steps = 24 * 4; // 15-minute resolution
        List<CurvePoint> points = new ArrayList<>(steps + 1);
        for (int i = 0; i <= steps; i++) {
            LocalDateTime t = dayStart.plusMinutes(i * 15L);
            double base = concentrationAt(logs, t, halfLifeHours);
            double whatIf = hypothetical != null
                    ? base + concentrationAt(List.of(hypothetical), t, halfLifeHours)
                    : base;
            points.add(new CurvePoint(t, base, whatIf));
        }
        return List.copyOf(points);
    }

    public double totalIntakeMg(List<DrinkLog> logs) {
        if (logs == null) {
            return 0.0;
        }
        return logs.stream().mapToDouble(DrinkLog::caffeineMg).sum();
    }

    /**
     * Resolves bedtime on the active day, treating early-morning times (before 06:00)
     * as after midnight.
     */
    public static LocalDateTime effectiveBedtime(LocalDate today, LocalTime bedtime) {
        LocalTime target = bedtime != null ? bedtime : LocalTime.of(23, 0);
        if (target.isBefore(LocalTime.of(6, 0))) {
            return today.plusDays(1).atTime(target);
        }
        return today.atTime(target);
    }
}
