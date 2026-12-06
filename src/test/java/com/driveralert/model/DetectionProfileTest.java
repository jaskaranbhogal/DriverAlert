package com.driveralert.model;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class DetectionProfileTest {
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
