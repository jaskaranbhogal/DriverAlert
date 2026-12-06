package com.driveralert.service;

import com.driveralert.capture.InputSource;
import com.driveralert.model.*;
import com.driveralert.model.PoseCalibrationResult.State;
import com.driveralert.service.PoseAnalysis.Action;
import com.driveralert.service.PoseAnalysis.Control;
import com.driveralert.ui.EarHistory;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class PoseIntegrationTest {
    private static final HeadPoseSettings SETTINGS = new HeadPoseSettings(true, 25, 20, 25, 300,
            15, 8, 100, 2500, 0, .08);
    private static final Control DEFAULT = new Control(SETTINGS, Action.APPLY);
    private final PoseAnalysis analysis = new PoseAnalysis();

    @Test
    void sessionStatsUseObservationIntervalsAndRemainIndependentOfEyes() {
        for (var type : InputSource.Type.values()) {
            var stats = new SessionStatistics(type, ms(1000), DetectionProfile.defaults());
            var pose = new PoseAnalysis();
            for (int time = 0; time <= 800; time += 100) {
                boolean reliable = time != 600;
                var eyes = EyeMetrics.unavailable(ms(time));
                var result = MonitoringResult.withoutObservation(DriverStatus.TRACKING_LOST, ms(time), 0,
                        MonitoringSettings.defaults());
                stats.observe(eyes, result, ms(1000 + time), DetectionProfile.defaults(), reliable);
                pose.observe(DEFAULT, estimate(0, time >= 100 && time <= 500 ? -30 : 0, 0, .02),
                        reliable, ms(time), ms(1000 + time), ms(250));
            }
            var summary = stats.finish(ms(1800), pose);
            assertEquals(1, summary.pose().sustainedHeadTurns());
            assertEquals(1, summary.pose().leftTurns());
            assertEquals(0, summary.pose().rightTurns());
            assertEquals(400, summary.pose().longestSustainedMillis().orElseThrow());
            assertEquals(30, summary.pose().maximumAbsoluteAngles().orElseThrow().yaw());
            assertEquals(600, summary.pose().validPoseMillis().orElseThrow());
            assertEquals(.75, summary.pose().coverage());
            assertEquals(400, summary.pose().nonNeutralMillis().orElseThrow());
            assertEquals(200.0 / 3, summary.pose().nonNeutralPercent(), 1e-10);
            assertEquals(0, summary.blinks());
        }
    }

    @Test
    void rejectsQualityLossEstimatedAndBackwardTimesAndKeepsChartBreak() {
        var good = observe(DEFAULT, 0, 0, 30, .03, true);
        assertTrue(good.estimate().isPresent());
        assertEquals(OrientationStatus.HEAD_TURNED_RIGHT, good.orientation());
        var badFit = observe(DEFAULT, 100, 0, 30, .09, true);
        assertTrue(badFit.estimate().isEmpty());
        assertFalse(badFit.sustained());
        assertTrue(observe(DEFAULT, 200, 0, 30, .01, false).relative().isEmpty());
        var resumed = observe(DEFAULT, 300, 0, 30, .01, true);
        assertNotEquals(good.segment(), resumed.segment());
        assertEquals(0, resumed.currentOrientationMillis());
        assertTrue(observe(DEFAULT, 299, 0, 30, .01, true).estimate().isEmpty());

        var history = new EarHistory();
        history.observe(0, -1, 250);
        history.breakTrace();
        for (int time = 200; time <= 90_000; time += 100) {
            history.observe(ms(time), -5, 250);
        }
        assertEquals(451, history.points().size());
        assertTrue(history.points().stream().allMatch(point -> point.ear() < 0));
    }

    @Test
    void recalibrationSuppressesEventsAndAppliesRelativeOrientation() {
        observe(DEFAULT, 0, 0, 0, .01, true);
        observe(DEFAULT, 100, 25, 0, .01, true);
        var start = new Control(SETTINGS, Action.CALIBRATE);
        for (int time = 200; time <= 5200; time += 100) {
            var current = observe(start, time, 4, 28, .01, true);
            assertTrue(current.relative().isEmpty());
            assertEquals(0, current.potentialNods());
            assertEquals(0, current.sustainedEvents());
        }
        var relative = observe(start, 5300, 4, 28, .01, true);
        assertEquals(State.SUCCEEDED, relative.calibration().state());
        assertEquals(PoseAngles.ZERO, relative.relative().orElseThrow());
        assertEquals(OrientationStatus.NEUTRAL, relative.orientation());
        var retry = new Control(SETTINGS, Action.CALIBRATE);
        assertEquals(State.COLLECTING, observe(retry, 5400, 4, 28, .01, true).calibration().state());
        var cancel = new Control(SETTINGS, Action.CANCEL);
        assertEquals(State.CANCELED, observe(cancel, 5500, 4, 28, .01, true).calibration().state());
        var reset = new Control(SETTINGS, Action.RESET);
        assertEquals(OrientationStatus.HEAD_TURNED_RIGHT, observe(reset, 5600, 4, 28, .01, true).orientation());
    }

    @Test
    void settingsBreakPendingEpisodesAndStaleSnapshotsClearAnglesAndAxes() {
        for (int time = 0; time <= 200; time += 100) observe(DEFAULT, time, 0, -30, .01, true);
        var change = new Control(new HeadPoseSettings(true, 26, 20, 25, 300,
                15, 8, 100, 2500, 0, .08), Action.APPLY);
        var pending = observe(change, 300, 0, -30, .01, true);
        assertFalse(pending.sustained());
        assertEquals(0, pending.currentOrientationMillis());
        for (int time = 400; time <= 500; time += 100) observe(change, time, 0, -30, .01, true);
        var pose = observe(change, 600, 0, -30, .01, true);
        assertTrue(pose.sustained());
        var result = new MonitoringResult(DriverStatus.MONITORING, new EyeMetrics(.3, .3, true, ms(600)),
                0, 0, 0, 10, MonitoringSettings.defaults());
        var snapshot = new MonitoringService.Snapshot(MonitoringService.State.RUNNING, "Face", 68, 10,
                "", null, ms(1000), result, InputSource.video(Path.of("fixture.mp4")), DetectionProfile.defaults(),
                com.driveralert.detection.CalibrationService.Progress.idle(), pose);
        assertTrue(snapshot.poseAt(ms(1250)).estimate().isPresent());
        var stale = snapshot.poseAt(ms(1251));
        assertTrue(stale.estimate().isEmpty());
        assertTrue(stale.relative().isEmpty());
        assertEquals(OrientationStatus.UNAVAILABLE, stale.orientation());
        assertEquals(0, stale.currentOrientationMillis());
        assertEquals(1, stale.sustainedEvents());
    }

    @Test
    void unavailableSessionHasNoFabricatedDurationOrAngles() {
        var pose = analysis.finish(ms(4000), false);
        assertTrue(pose.validPoseMillis().isEmpty());
        assertTrue(pose.nonNeutralMillis().isEmpty());
        assertTrue(pose.maximumAbsoluteAngles().isEmpty());
        assertTrue(Double.isNaN(pose.coverage()));
        assertTrue(Double.isNaN(pose.nonNeutralPercent()));
    }

    private HeadPoseMetrics observe(Control next, long time, double pitch, double yaw, double error, boolean reliable) {
        return analysis.observe(next, estimate(pitch, yaw, 0, error), reliable, ms(time), ms(time), ms(250));
    }

    private static HeadPoseEstimate estimate(double pitch, double yaw, double roll, double error) {
        var base = new Point2D(10, 10);
        return new HeadPoseEstimate(new PoseAngles(pitch, yaw, roll), error,
                new HeadPoseEstimate.Axes(base, new Point2D(20, 10), new Point2D(10, 20), new Point2D(15, 15)));
    }

    private static long ms(long millis) { return millis * 1_000_000; }
}
