package com.driveralert.model;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import com.driveralert.detection.DrowsinessDetector;
import static org.junit.jupiter.api.Assertions.*;

class DetectionProfileTest {
    @ParameterizedTest
    @EnumSource(DetectionProfile.Mode.class)
    void identicalBorderlineEarTriggersWarningOnlyAtHigherSensitivity(DetectionProfile.Mode mode) {
        var defaults = DetectionProfile.defaults().calibrated(.34);
        var low = defaults.edited(mode, .20, .26, -25, 1000, 2000).effective();
        var high = defaults.edited(mode, .20, .26, 25, 1000, 2000).effective();
        var lowDetector = new DrowsinessDetector(low);
        var highDetector = new DrowsinessDetector(high);
        for (int time = 0; time <= 2200; time += 100) {
            double ear = time == 0 ? .50 : .22;
            var frame = new EyeMetrics(ear, ear, true, time * 1_000_000L);
            var lowReading = lowDetector.observe(frame, 10);
            var highReading = highDetector.observe(frame, 10);
            assertEquals(DriverStatus.MONITORING, lowReading.status());
            if (time == 2100) {
                assertEquals(DriverStatus.DROWSINESS_WARNING, highReading.status());
                assertEquals(1, highReading.warningCount());
            }
        }
    }
    @Test
    void scalesBothThresholdsButRetainsHysteresisAndCustomDurations() {
        var profile = DetectionProfile.defaults().edited(DetectionProfile.Mode.MANUAL, .2, .26, 20, 700, 1_500);
        assertEquals(.24, profile.effective().closureThreshold(), 1e-12);
        assertEquals(.312, profile.effective().reopeningThreshold(), 1e-12);
        assertEquals(700, profile.effective().cautionMillis());
        assertEquals(1_500, profile.effective().warningMillis());
        assertEquals(MonitoringSettings.defaults(), DetectionProfile.defaults().effective());
    }

    @Test
    void rejectsInvalidManualOptionsAndRequiresAnAutomaticBaseline() {
        var profile = DetectionProfile.defaults();
        assertThrows(IllegalArgumentException.class,
                () -> profile.edited(DetectionProfile.Mode.MANUAL, .3, .22, 0, 800, 2_000));
        assertThrows(IllegalArgumentException.class,
                () -> profile.edited(DetectionProfile.Mode.MANUAL, .8, .9, 25, 800, 2_000));
        assertThrows(IllegalArgumentException.class,
                () -> profile.edited(DetectionProfile.Mode.MANUAL, .2, .22, 0, 499, 1_000));
        assertThrows(IllegalArgumentException.class,
                () -> profile.edited(DetectionProfile.Mode.MANUAL, .2, .22, 26, 800, 1_000));
        assertThrows(IllegalArgumentException.class,
                () -> profile.edited(DetectionProfile.Mode.CALIBRATED, 0, 0, 0, 800, 2_000));
    }
}
