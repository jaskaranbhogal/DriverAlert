package com.driveralert.detection;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class MouthCalibrationTest {
    @Test
    void collectsThreeContinuousPosesAndUsesQuantilesRobustToOutliers() {
        var calibration = new MouthCalibration();
        capture(calibration, 0, .05);
        assertEquals(MouthCalibration.Stage.OPEN, calibration.stage());
        capture(calibration, 1000, .31);
        assertEquals(MouthCalibration.Stage.WIDE, calibration.stage());
        capture(calibration, 2000, .71);
        var result = calibration.result().orElseThrow();
        assertTrue(.05 < result.close() && result.close() < result.open());
        assertTrue(result.open() < .31 && .31 < result.wide() && result.wide() < .71);
    }

    @Test
    void rejectsOverlappingPosesAndRestartsCaptureAfterMissingData() {
        var calibration = new MouthCalibration();
        calibration.capture();
        calibration.observe(.05, 0);
        calibration.observe(.05, 80_000_000);
        calibration.observe(Double.NaN, 140_000_000);
        assertEquals(0, calibration.progress());
        capture(calibration, 200, .10);
        capture(calibration, 1400, .12);
        capture(calibration, 2500, .65);
        assertTrue(calibration.complete());
        assertTrue(calibration.result().isEmpty());
    }

    @Test
    void timeAwareFilterResetsAndRespondsAtDifferentFrameRates() {
        var regular = new TimedSmoother(160, 45, Double.POSITIVE_INFINITY);
        var irregular = new TimedSmoother(160, 45, Double.POSITIVE_INFINITY);
        regular.observe(.10, 0);
        irregular.observe(.10, 0);
        for (long ms : new long[] {20, 40, 60}) regular.observe(.50, ms * 1_000_000);
        irregular.observe(.50, 33_000_000);
        assertEquals(regular.observe(.5, 80_000_000), irregular.observe(.5, 80_000_000), 1e-10);
        assertTrue(Double.isNaN(regular.observe(Double.NaN, 90_000_000)));
        assertEquals(.2, regular.observe(.2, 100_000_000));
        assertEquals(.45, regular.observe(.45, 400_000_000));
        regular.reset();
        assertEquals(.1, regular.observe(.1, 401_000_000));
    }

    private static void capture(MouthCalibration calibration, long offset, double center) {
        calibration.capture();
        for (int i = 0; i <= 10; i++) {
            calibration.observe(i == 2 ? .95 : center + .008 * (i % 3 - 1), (offset + i * 80) * 1_000_000);
        }
    }
}
