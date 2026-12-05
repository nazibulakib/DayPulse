package com.daypulse.vitality;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.assertEquals;

class SleepVerdictTest {

    @ParameterizedTest
    @CsvSource({
            " 0.0, 50.0, GREAT",
            "30.0, 50.0, GREAT",
            "30.1, 50.0, OK",
            "50.0, 50.0, OK",
            "50.1, 50.0, RISKY",
            "85.0, 50.0, RISKY",
            "35.0, 60.0, GREAT",
            "45.0, 60.0, OK",
            "65.0, 60.0, RISKY"
    })
    void evaluatesVerdictAcrossThresholds(double bedtimeMg, double thresholdMg, SleepVerdict expected) {
        assertEquals(expected, SleepVerdict.evaluate(bedtimeMg, thresholdMg));
    }
}
