package com.daypulse.vitality;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class CaffeineModelTest {

    private final CaffeineModel model = new CaffeineModel();
    private final LocalDate day = LocalDate.of(2026, 12, 5);

    /**
     * Table-driven proof of single-dose exponential half-life decay:
     * C(t) = dose * 0.5 ^ ((t - t_dose) / halfLife) for t >= t_dose, and 0 before t_dose.
     */
    @ParameterizedTest(name = "dose={0}mg, halfLife={1}h, elapsed={2}h -> expected={3}mg")
    @CsvSource({
            "100.0, 5.0, -1.0,  0.0",
            "100.0, 5.0,  0.0, 100.0",
            "100.0, 5.0,  5.0,  50.0",
            "100.0, 5.0, 10.0,  25.0",
            "100.0, 5.0, 15.0,  12.5",
            "120.0, 4.0,  2.0,  84.85281374",
            "160.0, 8.0,  8.0,  80.0",
            " 65.0, 3.0,  6.0,  16.25"
    })
    void singleDoseFollowsHalfLifeTable(double doseMg, double halfLifeHours, double elapsedHours, double expectedMg) {
        LocalDateTime doseTime = day.atTime(8, 0);
        LocalDateTime queryTime = doseTime.plusMinutes(Math.round(elapsedHours * 60.0));
        DrinkLog log = new DrinkLog("d1", "Test", "ESPRESSO", doseMg, doseTime);

        double actual = model.concentrationAt(List.of(log), queryTime, halfLifeHours);
        assertEquals(expectedMg, actual, 1e-4);
    }

    /**
     * Table-driven proof of linear superposition across multiple staggered doses:
     * Dose A: 120 mg at 09:00, Dose B: 65 mg at 14:00, half-life = 5.0 h.
     */
    @ParameterizedTest(name = "queryHour={0}:00 -> expectedSuperposition={1}mg")
    @CsvSource({
            " 9, 120.0",
            "14, 125.0",
            "19,  62.5",
            "23,  35.89682359"
    })
    void multipleDosesSuperposeLinearly(int queryHour, double expectedMg) {
        List<DrinkLog> logs = List.of(
                new DrinkLog("a", "Iced coffee", "ICED_COFFEE", 120.0, day.atTime(9, 0)),
                new DrinkLog("b", "Espresso", "ESPRESSO", 65.0, day.atTime(14, 0))
        );

        double actual = model.concentrationAt(logs, day.atTime(queryHour, 0), 5.0);
        assertEquals(expectedMg, actual, 1e-4);
    }

    @Test
    void whatIfPreviewAndAfterMidnightBedtimeResolveCorrectly() {
        DrinkLog morning = new DrinkLog("1", "Tea", "TEA", 45.0, day.atTime(8, 0));
        DrinkLog whatIf = new DrinkLog("2", "Espresso", "ESPRESSO", 65.0, day.atTime(18, 0));

        LocalDateTime bedtime = CaffeineModel.effectiveBedtime(day, LocalTime.of(0, 30));
        assertEquals(day.plusDays(1).atTime(0, 30), bedtime);

        double base = model.concentrationAt(List.of(morning), bedtime, 5.0);
        double withAnother = model.concentrationWithHypothetical(List.of(morning), whatIf, bedtime, 5.0);
        assertTrue(withAnother > base);
        assertEquals(base + 65.0 * Math.pow(0.5, 6.5 / 5.0), withAnother, 1e-4);
    }
}
