package com.driveralert.service;

import com.driveralert.capture.InputSource;
import com.driveralert.model.DetectionProfile;
import com.driveralert.model.DriverStatus;
import com.driveralert.model.EyeMetrics;
import com.driveralert.model.MonitoringResult;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class SessionStatisticsTest {
    private final DetectionProfile profile = DetectionProfile.defaults();

    @Test
    void computesDurationAndOnlyCreditsIntervalsBoundedByValidObservations() {
        var stats = new SessionStatistics(InputSource.Type.WEBCAM, ms(10_000), profile);
        add(stats, 10_100, 10_150, true, DriverStatus.MONITORING, 0, 0, 0);
        add(stats, 10_200, 10_250, true, DriverStatus.EYES_CLOSED, 40, 0, 0);
        add(stats, 10_300, 10_350, false, DriverStatus.TRACKING_LOST, 0, 0, 0);
        add(stats, 10_400, 10_450, true, DriverStatus.MONITORING, 0, 1, 0);
        add(stats, 11_000, 11_050, true, DriverStatus.EYES_CLOSED, 0, 1, 0);

        var summary = stats.finish(ms(11_200));
        assertEquals(1_200, summary.wallMillis());
        assertTrue(summary.mediaMillis().isEmpty());
        assertEquals(100, summary.validTrackingMillis().orElseThrow());
        assertEquals(1_100, summary.unavailableTrackingMillis().orElseThrow());
        assertEquals(1.0 / 12, summary.trackingCoverage(), 1e-12);
        assertEquals(40, summary.longestClosureMillis().orElseThrow());
        assertEquals(1, summary.blinks());
        assertEquals(4 / .9, summary.averageFps(), 1e-12);
    }

    @Test
    void distinguishesMediaTimeAndCountsCautionTransitionsOnce() {
        var stats = new SessionStatistics(InputSource.Type.VIDEO, ms(8_000), profile);
        add(stats, 0, 8_100, true, DriverStatus.CAUTION, 1_000, 0, 0);
        add(stats, 100, 8_500, true, DriverStatus.CAUTION, 1_100, 0, 0);
        add(stats, 200, 9_000, true, DriverStatus.DROWSINESS_WARNING, 2_000, 0, 1);
        add(stats, 350, 9_500, true, DriverStatus.DROWSINESS_WARNING, 2_150, 0, 1);
        var summary = stats.finish(ms(9_600));
        assertEquals(1_600, summary.wallMillis());
        assertEquals(350, summary.mediaMillis().orElseThrow());
        assertEquals(350, summary.validTrackingMillis().orElseThrow());
        assertEquals(1, summary.cautions());
        assertEquals(1, summary.warnings());
        assertEquals(2_150, summary.longestClosureMillis().orElseThrow());

        var empty = new SessionStatistics(InputSource.Type.VIDEO, ms(9_600), profile).finish(ms(9_700));
        assertEquals(0, empty.warnings());
        assertTrue(empty.mediaMillis().isEmpty());
        assertTrue(empty.longestClosureMillis().isEmpty());
        assertTrue(Double.isNaN(empty.trackingCoverage()));
        assertTrue(Double.isNaN(empty.averageFps()));
    }

    @Test
    void recordsEstimatedTimingAndThresholdChanges() {
        var stats = new SessionStatistics(InputSource.Type.VIDEO, ms(8_000), profile);
        var changed = profile.calibrated(.34);
        var eyes = EyeMetrics.unavailable(0);
        var outcome = new MonitoringResult(DriverStatus.TRACKING_LOST, eyes, 0, 0, 0, 10, changed.effective());
        stats.observe(eyes, outcome, ms(8_500), changed, false);
        var summary = stats.finish(ms(9_000));
        assertTrue(summary.thresholdsChanged());
        assertTrue(summary.estimatedMediaTiming());
        assertEquals(changed, summary.profile());
    }

    private void add(SessionStatistics stats, long timestamp, long wall, boolean valid, DriverStatus status,
                     long elapsed, int blinks, int warnings) {
        var eyes = new EyeMetrics(.2, .2, valid, ms(timestamp));
        stats.observe(eyes, new MonitoringResult(status, eyes, elapsed, blinks, warnings, 12, profile.effective()),
                ms(wall), profile, true);
    }

    private static long ms(long value) {
        return value * 1_000_000;
    }
}
