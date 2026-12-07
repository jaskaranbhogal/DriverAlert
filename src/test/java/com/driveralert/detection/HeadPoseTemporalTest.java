package com.driveralert.detection;

import com.driveralert.model.HeadPoseSettings;
import com.driveralert.model.OrientationStatus;
import com.driveralert.model.PoseAngles;
import com.driveralert.model.PoseCalibrationResult.State;
import java.util.Optional;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class HeadPoseTemporalTest {
    private static final HeadPoseSettings SETTINGS = HeadPoseSettings.defaults();
    private final HeadOrientationDetector orientation = new HeadOrientationDetector();
    private final HeadNodDetector nod = new HeadNodDetector();

    @Test
    void smoothsAlongShortestArcAndUsesElapsedTime() {
        var smoothing = new PoseSmoother();
        smoothing.observe(new PoseAngles(0, 0, 179), ns(0), 100, ns(250));
        var halfway = smoothing.observe(new PoseAngles(10, 0, -179), ns(100), 100, ns(250));
        double weight = 1 - Math.exp(-1);
        assertEquals(10 * weight, halfway.pitch(), 1e-10);
        assertEquals(PoseAngles.wrap(179 + 2 * weight), halfway.roll(), 1e-10);
        var later = smoothing.observe(new PoseAngles(10, 0, -179), ns(150), 100, ns(250));
        assertEquals(10 * (1 - Math.exp(-1.5)), later.pitch(), 1e-10);
        assertEquals(15, smoothing.observe(new PoseAngles(15, 0, 0), ns(600), 100, ns(250)).pitch());
        assertNull(smoothing.observe(null, ns(700), 100, ns(250)));
        assertEquals(25, smoothing.observe(new PoseAngles(25, 0, 0), ns(750), 100, ns(250)).pitch());
        assertNull(smoothing.observe(PoseAngles.ZERO, ns(750), 100, ns(250)));
    }

    @Test
    void robustCalibrationRejectsOutliersAndKeepsNeutralOnFailureOrCancel() {
        var neutral = new PoseAngles(3, -7, 1);
        var attempt = new HeadPoseCalibration(0, Optional.empty());
        for (int t = 0; t < 5000; t += 100) {
            attempt.observe(t == 1200 || t == 3600 ? new PoseAngles(-21, 30, 0) : neutral, ns(t), ns(250));
        }
        var success = attempt.observe(neutral, ns(5000), ns(250));
        assertEquals(State.SUCCEEDED, success.state());
        assertEquals(neutral, success.neutral().orElseThrow());
        var retry = new HeadPoseCalibration(ns(6000), success.neutral());
        for (int t = 6000; t < 11000; t += 100) {
            retry.observe(t % 200 == 0 ? neutral : new PoseAngles(30, 40, 0), ns(t), ns(250));
        }
        var failed = retry.observe(null, ns(11000), ns(250));
        assertEquals(State.FAILED, failed.state());
        assertEquals(neutral, failed.neutral().orElseThrow());
        var canceled = new HeadPoseCalibration(ns(12000), failed.neutral()).cancel();
        assertEquals(State.CANCELED, canceled.state());
        var empty = new HeadPoseCalibration(ns(13000), canceled.neutral());
        empty.observe(neutral, ns(13000), ns(250));
        assertEquals(State.FAILED, empty.observe(null, ns(18000), ns(250)).state());
    }

    @Test
    void calibrationRequiresCoverageEvenWithManySamples() {
        var calibration = new HeadPoseCalibration(0, Optional.empty());
        for (int time = 0; time < 5000; time += 50) {
            calibration.observe(time % 100 == 0 ? PoseAngles.ZERO : null, ns(time), ns(250));
        }
        assertEquals(State.FAILED, calibration.observe(PoseAngles.ZERO, ns(5000), ns(250)).state());
    }

    @Test
    void briefTurnDoesNotCountAndSustainedTurnsCountOncePerSide() {
        assertEquals(OrientationStatus.HEAD_TURNED_LEFT, orient(0, 0, -26, 0).status());
        assertEquals(OrientationStatus.HEAD_TURNED_LEFT, orient(200, 0, -20, 0).status());
        assertEquals(OrientationStatus.NEUTRAL, orient(400, 0, -18, 0).status());
        assertEquals(0, orientation.events());

        for (int time = 500; time <= 3100; time += 200) {
            var sample = orient(time, 0, -30, 0);
            assertEquals(time >= 2500, sample.sustained());
        }
        for (int time = 3300; time <= 5500; time += 200) {
            orient(time, 0, 28, 0);
        }
        assertEquals(1, orientation.leftTurns());
        assertEquals(1, orientation.rightTurns());
        assertEquals(2, orientation.events());
        assertEquals(2800, orientation.longestSustainedMillis().orElseThrow());
    }

    @Test
    void separatesDownUpAndTiltAndNeverCreditsLossOrLargeGaps() {
        assertEquals(OrientationStatus.HEAD_DOWN, orient(0, 21, 0, 0).status());
        assertEquals(OrientationStatus.HEAD_DOWN, orient(100, 16, 0, 0).status());
        assertEquals(OrientationStatus.HEAD_UP, orient(200, -22, 0, 0).status());
        assertEquals(OrientationStatus.HEAD_TILTED, orient(300, 0, 0, -27).status());
        var gap = orient(1000, 0, 0, -28);
        assertEquals(0, gap.validNanos());
        assertEquals(0, gap.durationMillis());
        assertEquals(OrientationStatus.UNAVAILABLE, orient(1000, 0, 0, -28).status());
        assertEquals(OrientationStatus.UNAVAILABLE, orientation.observe(null, ns(1100), ns(250), SETTINGS).status());
        assertEquals(0, orientation.events());
    }

    @Test
    void countsTwoCompleteNodsWithPeakAndDuration() {
        completeNod(0);
        assertEquals(1, nod.count());
        assertEquals(300, nod.last().orElseThrow().durationMillis());
        assertEquals(23, nod.last().orElseThrow().peakPitchDegrees());
        completeNod(600);
        assertEquals(2, nod.count());
    }

    @Test
    void interpolatesShortNodAtThresholdCrossingsWithTwoSupportingSamples() {
        pitch(0, 0);
        pitch(60, 9);
        pitch(120, 23);
        pitch(180, 23);
        pitch(240, 7);
        assertEquals(1, nod.count());
        assertEquals(23, nod.last().orElseThrow().peakPitchDegrees());
    }

    @Test
    void neutralFrameSeparatesYawFromPitchAndRollOnAnAngledBaseline() {
        var neutral = new PoseAngles(25, 0, 0);
        // Euler angles for a 20-degree local yaw composed with a 25-degree neutral pitch.
        var measured = new PoseAngles(26.392181810245585, 18.05775517198226, 8.744724578895836);
        var relative = measured.inNeutralFrame(neutral);
        assertEquals(0, relative.pitch(), 1e-10);
        assertEquals(20, relative.yaw(), 1e-10);
        assertEquals(0, relative.roll(), 1e-10);
    }

    @Test
    void rejectsSmallSingleFrameSustainedAndInterruptedNods() {
        pitch(0, 0);
        pitch(100, 11);
        pitch(200, 7);
        pitch(300, 25);
        pitch(400, 5);
        pitch(500, 17);
        pitch(600, 18);
        pitch(700, Double.NaN);
        pitch(800, 20);
        pitch(900, 6);
        for (int t = 1000; t <= 3800; t += 100) pitch(t, 25);
        pitch(3900, 6);
        assertEquals(0, nod.count());
    }

    private HeadOrientationDetector.Reading orient(long time, double pitch, double yaw, double roll) {
        return orientation.observe(new PoseAngles(pitch, yaw, roll), ns(time), ns(250), SETTINGS);
    }

    private void completeNod(long start) {
        pitch(start, 0);
        pitch(start + 100, 11);
        pitch(start + 200, 20);
        pitch(start + 300, 23);
        pitch(start + 400, 6);
    }

    private void pitch(long time, double pitch) {
        nod.observe(pitch, true, ns(time), ns(250), SETTINGS);
    }

    private static long ns(long millis) { return millis * 1_000_000; }
}
