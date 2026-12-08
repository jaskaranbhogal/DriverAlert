package com.driveralert.service;

import com.driveralert.capture.InputSource;
import com.driveralert.model.DetectionProfile;
import com.driveralert.model.DriverStatus;
import com.driveralert.model.EyeMetrics;
import com.driveralert.model.FatigueSettings;
import com.driveralert.model.MouthMetrics.Status;
import com.driveralert.service.MonitoringService.Snapshot;
import com.driveralert.service.MonitoringService.State;
import com.driveralert.service.SessionAnalysis.Action;
import com.driveralert.service.SessionAnalysis.Control;
import com.driveralert.ui.DashboardReadings;
import com.driveralert.vision.LandmarkDetector.Landmark;
import java.util.ArrayList;
import java.util.Collections;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class FatigueIntegrationTest {
    private final DetectionProfile profile = DetectionProfile.defaults();
    private final FatigueSettings settings = new FatigueSettings(.50, .35, 500, 1_000, 200, .70);
    private final Control control = new Control(profile, settings, Action.APPLY);
    private final SessionAnalysis analysis = new SessionAnalysis(profile, settings);

    @Test
    void sharedAnalysisPublishesTrackingBlinkRateYawnRateAndSessionStatistics() {
        for (var type : InputSource.Type.values()) {
            var session = new SessionAnalysis(profile, settings);
            var stats = new SessionStatistics(type, ms(10_000), profile);
            SessionAnalysis.Reading reading = null;
            for (int time = 0; time <= 1_000; time += 100) {
                double ear = time == 100 || time == 200 ? .10 : time == 300 ? .21 : .30;
                double mar = time >= 400 && time <= 900 ? .60 : .20;
                var eye = eyes(time, ear);
                reading = session.observe(control, eye, mar, true, 10, ms(10_000 + time));
                stats.observe(eye, reading.detection(), ms(10_000 + time), profile, true);
                stats.observeFatigue(reading.fatigue());
            }
            var detection = reading.detection();
            assertEquals(DriverStatus.MONITORING, detection.status());
            assertEquals(0, detection.warningCount());
            assertEquals(1, detection.blinkCount());
            var metrics = detection.fatigue();
            assertEquals(30, metrics.rollingClosurePercent());
            assertEquals(60, metrics.blinksPerMinute());
            assertEquals(60, metrics.yawnsPerMinute());
            assertEquals(600, metrics.mouth().lastCompletedOpeningMillis().orElseThrow());
            var summary = stats.finish(ms(11_000)).fatigue();
            assertEquals(1, summary.potentialYawns());
            assertEquals(600, summary.longestMouthOpeningMillis().orElseThrow());
            assertEquals(30, summary.sessionEyeClosurePercent());
            assertEquals(300, summary.eyeEvents().averageBlinkMillis().orElseThrow());
            assertEquals(1, summary.eyeCoverage());
            assertEquals(1, summary.mouthCoverage());
            var reset = new SessionAnalysis(profile, settings).observe(control, eyes(0, .30), .30, true, 10, 0);
            assertEquals(0, reset.detection().fatigue().mouth().potentialYawns());
            assertTrue(reset.detection().fatigue().eyeEvents().averageBlinkMillis().isEmpty());
            assertTrue(Double.isNaN(reset.detection().fatigue().blinksPerMinute()));
        }
    }

    @Test
    void calibrationAndThresholdChangesResetEyeWindowAndSuppressPotentialYawns() {
        sample(control, 0, .30, .60, true);
        sample(control, 100, .30, .60, true);
        assertEquals(0, sample(control, 200, .30, .60, true).rollingClosurePercent());

        var calibrated = new Control(profile.calibrated(.40), settings, Action.APPLY);
        assertTrue(Double.isNaN(sample(calibrated, 300, .30, .60, true).rollingClosurePercent()));
        sample(calibrated, 400, .30, .60, true);
        assertEquals(0, sample(calibrated, 500, .30, .20, true).rollingClosurePercent());

        var calibrate = new Control(calibrated.profile(), settings, Action.CALIBRATE);
        for (int time = 600; time <= 1400; time += 100) {
            var during = sample(calibrate, time, .30, .60, true);
            assertEquals(Status.UNAVAILABLE, during.mouth().status());
            assertEquals(1, during.mouth().potentialYawns());
            assertTrue(Double.isNaN(during.rollingClosurePercent()));
        }
        var canceled = new Control(calibrated.profile(), settings, Action.CANCEL);
        assertEquals(0, sample(canceled, 1500, .30, .60, true).mouth().openingMillis());
    }

    @Test
    void mouthSettingsResetMouthOnlyAndRollingSettingsResetBothWindows() {
        sample(control, 0, .30, .60, true);
        sample(control, 100, .30, .60, true);
        assertEquals(0, sample(control, 200, .30, .60, true).rollingClosurePercent());
        var changedMouth = new Control(profile, new FatigueSettings(.55, .30, 700, 1000, 200, .70), Action.APPLY);
        var afterMouthEdit = sample(changedMouth, 300, .30, .65, true);
        assertEquals(0, afterMouthEdit.rollingClosurePercent());
        assertEquals(0, afterMouthEdit.mouth().openingMillis());
        assertTrue(Double.isNaN(afterMouthEdit.yawnsPerMinute()));
        var changedWindow = new Control(profile, new FatigueSettings(.55, .30, 700, 2000, 500, .70), Action.APPLY);
        var afterWindowEdit = sample(changedWindow, 400, .30, .65, true);
        assertTrue(Double.isNaN(afterWindowEdit.rollingClosurePercent()));
        assertEquals(100, afterWindowEdit.mouth().openingMillis());
    }

    @Test
    void firstReliablePostGapFrameSeedsTheNextIntervalWithoutCreditingTheGap() {
        analysis.observe(control, eyes(0, .30), .20, true, 10, 0);
        var afterGap = analysis.observe(control, eyes(500, .10), .20, true, 10, ms(500));
        assertEquals(DriverStatus.TRACKING_LOST, afterGap.detection().status());
        assertEquals(0, afterGap.fatigue().validEyeNanos());
        var next = analysis.observe(control, eyes(600, .10), .20, true, 10, ms(600));
        assertEquals(ms(100), next.fatigue().validEyeNanos());
        assertEquals(ms(100), next.fatigue().closedEyeNanos());
    }

    @Test
    void unavailableTimingAndSkippedFramesBreakChartContinuity() {
        var before = sample(control, 0, Double.NaN, .60, true);
        assertEquals(Status.MOUTH_OPEN, before.mouth().status());
        assertEquals(0, before.mouth().openingMillis());
        var untimed = sample(control, 100, .30, .60, false);
        assertEquals(Status.UNAVAILABLE, untimed.mouth().status());
        assertTrue(Double.isNaN(untimed.rollingClosurePercent()));
        var resumed = sample(control, 200, .30, .60, true);
        assertNotEquals(before.mouthSegment(), resumed.mouthSegment());
        assertEquals(0, resumed.mouth().openingMillis());
        var badOrder = sample(control, 175, .30, .60, true);
        assertEquals(Status.UNAVAILABLE, badOrder.mouth().status());
        assertEquals(0, sample(control, 250, .30, .60, true).mouth().openingMillis());
    }

    @Test
    void staleSnapshotClearsMouthAndRollingReadingsWithoutDiscardingHistoricalCount() {
        SessionAnalysis.Reading result = null;
        for (int time = 0; time <= 1100; time += 100) {
            result = analysis.observe(control, eyes(time, .30), time == 500 ? .20 : .60, true, 10, ms(1000 + time));
        }
        var snapshot = new Snapshot(State.RUNNING, "Tracked", 68, 10, "", null, ms(2100), result.detection());
        assertEquals(Status.SUSTAINED_WIDE_OPENING, snapshot.detectionAt(ms(2350)).fatigue().mouth().status());
        var stale = DashboardReadings.effectiveDetection(snapshot, ms(2351)).fatigue();
        assertEquals(Status.UNAVAILABLE, stale.mouth().status());
        assertEquals(1, stale.mouth().potentialYawns());
        assertEquals(0, stale.mouth().openingMillis());
        assertTrue(Double.isNaN(stale.mouth().mar()));
        assertTrue(Double.isNaN(stale.rollingClosurePercent()));
    }

    @Test
    void extractsIndependentEyeAndMouthMeasurementsFromOneFit() {
        var points = new ArrayList<>(Collections.nCopies(68, new Landmark(5, 5)));
        for (int start : new int[] {36, 42}) {
            points.set(start + 3, new Landmark(15, 5));
        }
        points.set(64, new Landmark(15, 5));
        assertEquals(0, MonitoringService.measureMouth(points));
        assertTrue(MonitoringService.measureEyes(points, 10).trackingValid());
        points.set(60, null);
        assertTrue(Double.isNaN(MonitoringService.measureMouth(points)));
        assertTrue(MonitoringService.measureEyes(points, 20).trackingValid());
        points.set(60, new Landmark(5, 5));
        points.set(42, null);
        assertEquals(0, MonitoringService.measureMouth(points));
        var eyes = MonitoringService.measureEyes(points, 30);
        assertFalse(eyes.trackingValid());
        assertFalse(eyes.leftValid());
        assertTrue(eyes.rightValid());
    }

    private com.driveralert.model.FatigueMetrics sample(Control next, long time, double ear, double mar,
                                                       boolean reliable) {
        return analysis.observe(next, eyes(time, ear), mar, reliable, 30, ms(time)).detection().fatigue();
    }

    private static EyeMetrics eyes(long time, double ear) {
        return new EyeMetrics(ear, ear, Double.isFinite(ear), ms(time));
    }

    private static long ms(long time) {
        return time * 1_000_000;
    }
}
