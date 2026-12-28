package com.daypulse.logic;

import com.daypulse.model.CityLocation;
import com.daypulse.model.TemperatureUnit;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import com.daypulse.model.CommuteAdvice;
import com.daypulse.model.CommuteWindow;
import com.daypulse.model.HourlyPoint;
import com.daypulse.model.WeatherCondition;
import com.daypulse.model.WeatherSnapshot;

class CommuteAdvisorTest {

    @Test
    void selectsCleanDryDaylightWindowOverPollutedOrRainySlots() {
        LocalDateTime base = LocalDateTime.of(2026, 12, 5, 6, 0);
        List<HourlyPoint> hours = new ArrayList<>();
        for (int i = 0; i < 12; i++) {
            int aqi = (i >= 4 && i <= 6) ? 35 : 140; // 10:00-13:00 is clean
            int rain = (i >= 8) ? 75 : 5;            // evening is rainy
            double temp = (i >= 4 && i <= 6) ? 23.0 : 31.0;
            hours.add(new HourlyPoint(base.plusHours(i), temp, rain, 3.0, WeatherCondition.CLEAR, 10, 15.0, aqi));
        }
        WeatherSnapshot snapshot = new WeatherSnapshot(
                CityLocation.DHAKA, 24.0, WeatherCondition.CLEAR, 10, 3.0, 20.0, 140,
                LocalTime.of(6, 15), LocalTime.of(17, 15), hours, Instant.now(), false);

        CommuteAdvisor advisor = new CommuteAdvisor();
        CommuteAdvice advice = advisor.advise(snapshot, TemperatureUnit.CELSIUS);

        CommuteWindow best = advice.bestWindow();
        assertTrue(Duration.between(best.start(), best.end()).toMinutes() >= 60);
        assertTrue(best.start().getHour() >= 10 && best.start().getHour() <= 11);
        assertTrue(best.daylight());
        assertFalse(advice.alternatives().isEmpty());
        assertEquals(List.of("No extra weather gear needed"), advice.gearAdvice());
    }

    @Test
    void recommendsMaskUmbrellaAndSunscreenAtExactThresholds() {
        List<String> allGear = CommuteAdvisor.gearFor(101, 40, 6.0);
        assertEquals(3, allGear.size());
        assertTrue(allGear.stream().anyMatch(s -> s.startsWith("Mask")));
        assertTrue(allGear.stream().anyMatch(s -> s.startsWith("Umbrella")));
        assertTrue(allGear.stream().anyMatch(s -> s.startsWith("Sunscreen")));

        List<String> borderlineClean = CommuteAdvisor.gearFor(100, 39, 5.9);
        assertEquals(List.of("No extra weather gear needed"), borderlineClean);
    }
}
