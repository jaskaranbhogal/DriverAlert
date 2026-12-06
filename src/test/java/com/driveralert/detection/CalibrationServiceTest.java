package com.driveralert.detection;

import com.driveralert.model.DetectionProfile;
import com.driveralert.model.EyeMetrics;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class CalibrationServiceTest {
    @Test
    void medianAndPersonalizedThresholdsIgnoreBlinksAndOutliers() {
        var service = new CalibrationService(0, 250);
        CalibrationService.Progress reading = null;
        for (int i = 0; i <= 50; i++) {
            double ear = switch (i) {
                case 7 -> 0.03;
                case 15 -> 0.65;
                case 31 -> Double.NaN;
                default -> 0.32;
            };
            long now = i * 100_000_000L;
            reading = service.observe(new EyeMetrics(ear, ear, true, now), now);
        }
        assertNotNull(reading);
        assertEquals(CalibrationService.State.SUCCEEDED, reading.state());
        assertEquals(48, reading.samples());
        assertEquals(0.32, reading.baseline(), 1e-12);
        var settings = DetectionProfile.defaults().calibrated(reading.baseline()).effective();
        assertEquals(0.224, settings.closureThreshold(), 1e-12);
        assertEquals(0.256, settings.reopeningThreshold(), 1e-12);
    }

    @Test
    void manyClusteredSamplesCannotMeetCoverage() {
        var service = new CalibrationService(0, 250);
        for (long now = 0; now < 1_000_000_000; now += 25_000_000) {
            service.observe(new EyeMetrics(.32, .32, true, now), now);
        }
        var result = service.observe(EyeMetrics.unavailable(5_000_000_000L), 5_000_000_000L);
        assertEquals(CalibrationService.State.FAILED, result.state());
        assertTrue(result.samples() >= 20);
    }

    @Test
    void invalidAsymmetricAndTooFewSamplesFail() {
        var service = new CalibrationService(0, 250);
        service.observe(new EyeMetrics(.1, .7, true, 0), 0);
        service.observe(new EyeMetrics(.32, .33, true, 100_000_000), 100_000_000);
        var result = service.observe(new EyeMetrics(-.5, Double.NaN, true, 5_000_000_000L), 5_000_000_000L);
        assertEquals(CalibrationService.State.FAILED, result.state());
        assertEquals(1, result.samples());
        assertTrue(Double.isNaN(result.baseline()));
    }
}
