package com.daypulse.logic;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;

/**
 * Timezone-aware date, time, and relative-age formatting utilities.
 * Uses explicit {@link ZoneId} and injectable {@link Clock} for deterministic behavior.
 */
public final class TimeUtil {

    private static final DateTimeFormatter HEADER_DATE = DateTimeFormatter.ofPattern("EEEE, MMM d");
    private static final DateTimeFormatter TIME_24H = DateTimeFormatter.ofPattern("HH:mm");
    private static final DateTimeFormatter TIME_12H = DateTimeFormatter.ofPattern("h:mm a");

    private TimeUtil() {
    }

    public static ZoneId safeZone(String zoneId) {
        if (zoneId == null || zoneId.isBlank()) {
            return ZoneId.systemDefault();
        }
        try {
            return ZoneId.of(zoneId.trim());
        } catch (Exception ignored) {
            return ZoneId.systemDefault();
        }
    }

    public static ZonedDateTime nowInZone(Clock clock, String zoneId) {
        return ZonedDateTime.ofInstant(clock.instant(), safeZone(zoneId));
    }

    public static LocalDate todayInZone(Clock clock, String zoneId) {
        return nowInZone(clock, zoneId).toLocalDate();
    }

    public static String formatHeaderDate(ZonedDateTime dateTime) {
        return dateTime.format(HEADER_DATE);
    }

    public static String formatTime(LocalTime time, boolean use24Hour) {
        if (use24Hour) {
            return time.format(TIME_24H);
        }
        return time.format(TIME_12H);
    }

    public static String greetingFor(LocalTime time, String userName) {
        int hour = time.getHour();
        String base;
        if (hour < 12) {
            base = "Good morning";
        } else if (hour < 17) {
            base = "Good afternoon";
        } else {
            base = "Good evening";
        }
        if (userName == null || userName.isBlank()) {
            return base;
        }
        return base + ", " + userName.trim();
    }

    public static String formatRelativeAge(Instant then, Instant now) {
        if (then == null || now == null) {
            return "just now";
        }
        Duration age = Duration.between(then, now);
        if (age.isNegative() || age.toSeconds() < 45) {
            return "just now";
        }
        long minutes = age.toMinutes();
        if (minutes < 60) {
            return minutes + "m ago";
        }
        long hours = age.toHours();
        if (hours < 24) {
            return hours + "h ago";
        }
        return age.toDays() + "d ago";
    }
}
