package com.driveralert.model;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class FatigueSettingsTest {
    @Test
    void documentedDefaults() {
        assertEquals(new FatigueSettings(.45, .35, 1500, 60_000, 10_000, .70), FatigueSettings.defaults());
    }

    @Test
    void rejectsUnusableMouthThresholdsAndDurations() {
        assertThrows(IllegalArgumentException.class, () -> new FatigueSettings(.30, .35, 1500, 1000, 100, .7));
        assertThrows(IllegalArgumentException.class, () -> new FatigueSettings(Double.NaN, .35, 1500, 1000, 100, .7));
        assertThrows(IllegalArgumentException.class, () -> new FatigueSettings(2.1, .35, 1500, 1000, 100, .7));
        assertThrows(IllegalArgumentException.class, () -> new FatigueSettings(.5, .35, Long.MAX_VALUE, 1000, 100, .7));
    }

    @Test
    void rejectsUnusableRollingWindowsAndCoverage() {
        assertThrows(IllegalArgumentException.class, () -> new FatigueSettings(.5, .35, 1500, 100, 200, .7));
        assertThrows(IllegalArgumentException.class, () -> new FatigueSettings(.5, .35, 1500, 300_001, 100, .7));
        assertThrows(IllegalArgumentException.class, () -> new FatigueSettings(.5, .35, 1500, 1000, 100, 0));
        assertThrows(IllegalArgumentException.class, () -> new FatigueSettings(.5, .35, 1500, 1000, 100, 1.01));
    }
}
