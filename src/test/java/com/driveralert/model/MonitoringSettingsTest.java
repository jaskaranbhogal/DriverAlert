package com.driveralert.model;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.assertThrows;

class MonitoringSettingsTest {
    @ParameterizedTest
    @CsvSource({"0,.23", "NaN,.23", ".20,Infinity", ".23,.23", ".24,.23"})
    void rejectsInvalidThresholds(double closure, double reopening) {
        assertThrows(IllegalArgumentException.class,
                () -> new MonitoringSettings(closure, reopening, 60, 500, 1_000, 2_000, 250));
    }

    @ParameterizedTest
    @CsvSource({"0,500,1000,2000,250", "501,500,1000,2000,250", "60,1000,1000,2000,250",
            "60,500,1000,1000,250", "60,500,1000,2000,0", "60,500,1000,9223372036854775807,250",
            "60,500,1000,2000,9223372036854775807"})
    void rejectsInvalidDurations(long min, long max, long caution, long warning, long gap) {
        assertThrows(IllegalArgumentException.class,
                () -> new MonitoringSettings(0.20, 0.23, min, max, caution, warning, gap));
    }
}
