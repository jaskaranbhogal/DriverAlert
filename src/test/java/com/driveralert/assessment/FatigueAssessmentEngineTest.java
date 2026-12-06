package com.driveralert.assessment;

import com.driveralert.model.*;
import com.driveralert.model.AssessmentEvidence.Indicator;
import java.util.Optional;
import java.util.OptionalLong;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class FatigueAssessmentEngineTest {
    private static final AssessmentSettings FAST = config(AssessmentSettings.defaults().weights(), 1_000);
    private final FatigueAssessmentEngine engine = new FatigueAssessmentEngine(FAST);
    private final HeadPoseMetrics unavailable = HeadPoseMetrics.empty(HeadPoseSettings.defaults());

    @Test
    void exposesPartialRangeWithoutRenormalizingAndClearsScoresOnLoss() {
        var first = observe(0, 0, true, true, true, 0, 0, 0, 0, 0, FAST, 0);
        assertEquals(AssessmentLevel.COLLECTING_DATA, first.level());
        assertEquals(35, first.availableWeight());
        var open = observe(100, 100, true, true, true, 0, 0, 0, 0, 0, FAST, 0);
        assertEquals(0, open.score().orElseThrow());
        assertEquals(AssessmentLevel.LOW, open.level());
        var loss = observe(200, 100, true, true, false, 1400, 0, 0, 0, 0, FAST, 0);
        assertTrue(loss.score().isEmpty());
        assertEquals(90, loss.availableWeight());
        assertEquals(24.5, loss.observedPoints(), 1e-10);
        assertEquals(34.5, loss.possibleMaximum(), 1e-10);
        assertEquals(AssessmentLevel.INSUFFICIENT_DATA, loss.level());
        assertFalse(loss.notificationActive());
        assertNotEquals(open.segment(), loss.segment());
    }

    @Test
    void stage5CoverageGateStillAppliesWhenAssessmentWindowIsReady() {
        var incomplete = detection(0, true, true, 0, 0, 0, 0);
        var old = incomplete.fatigue();
        incomplete = incomplete.withFatigue(new FatigueMetrics(old.settings(), old.mouth(), old.eyeEvents(),
                Double.NaN, Double.NaN, Double.NaN, .3, .2, 0, 0));
        engine.observe(new FatigueAssessmentEngine.Observation(incomplete, pose(0), true, 0, 0, 0, false), FAST, 0);
        var second = new MonitoringResult(DriverStatus.MONITORING, new EyeMetrics(.30, .30, true, ms(200)), 0,
                0, 0, 10, incomplete.settings(), incomplete.fatigue());
        var result = engine.observe(new FatigueAssessmentEngine.Observation(second, pose(0), true,
                ms(200), 0, ms(200), false), FAST, 0);
        assertTrue(result.score().isEmpty());
        assertEquals(45, result.availableWeight());
        assertEquals(AssessmentLevel.COLLECTING_DATA, result.level());
    }

    @Test
    void countsEventsOnceExpiresThemAndNodsIgnoreOrientationTotals() {
        observe(0, 0, true, true, true, 0, 0, 0, 0, 0, FAST, 0);
        var event = observe(100, 100, true, true, true, 0, 1, 1, 1, 1, FAST, 0);
        assertEquals(5, points(event, Indicator.YAWNING), 1e-10);
        assertEquals(10.0 / 3, points(event, Indicator.NODS), 1e-10);
        var repeated = observe(200, 100, true, true, true, 0, 1, 1, 1, 1, FAST, 0);
        assertEquals(points(event, Indicator.YAWNING), points(repeated, Indicator.YAWNING));
        assertEquals(points(event, Indicator.NODS), points(repeated, Indicator.NODS));
        for (int time = 300; time < 1100; time += 100) {
            observe(time, 100, true, true, true, 0, 1, 1, 1, 1, FAST, 0);
        }
        var expired = observe(1100, 100, true, true, true, 0, 1, 1, 1, 1, FAST, 0);
        assertEquals(0, expired.score().orElseThrow());
    }

    @Test
    void restartsWarmupAfterCalibrationAndEditsAndRetainsSessionMaximum() {
        observe(0, 0, true, true, true, 0, 0, 0, 0, 0, FAST, 0);
        var high = observe(100, 100, true, true, true, 600, 0, 0, 1, 1, FAST, 0);
        assertTrue(high.score().orElseThrow() > 0);
        var d = detection(200, true, true, 0, 1, 0, 0);
        var during = engine.observe(new FatigueAssessmentEngine.Observation(d, pose(2), true, ms(100), 0, ms(100), true),
                FAST, 0);
        assertEquals(AssessmentLevel.CALIBRATING, during.level());
        assertTrue(during.score().isEmpty());
        assertEquals(0, during.availableWeight());
        var after = observe(300, 100, true, true, true, 0, 0, 0, 1, 2, FAST, 0);
        assertEquals(AssessmentLevel.COLLECTING_DATA, after.level());
        var edited = config(new AssessmentSettings.Weights(100, 0, 0, 0, 0), 500);
        var next = observe(400, 100, true, true, false, 0, 0, 0, 1, 2, edited, 1);
        assertEquals(0, next.score().orElseThrow());
        var summary = engine.finish(ms(500), true, 1);
        assertTrue(summary.settingsChanged());
        assertEquals(edited, summary.settings());
        assertEquals(1, summary.directEarWarnings());
        assertEquals(high.score(), summary.maximumScore());
    }

    @Test
    void rejectsDuplicateBackwardAndUnreliableTimingAndDropsGapDuration() {
        observe(0, 0, true, true, true, 0, 0, 0, 0, 0, FAST, 0);
        assertTrue(observe(100, 100, true, true, true, 0, 0, 0, 0, 0, FAST, 0).score().isPresent());
        var d = detection(100, true, true, 2000, 0, 0, 0);
        var repeated = engine.observe(new FatigueAssessmentEngine.Observation(d, pose(0), true, 0, 0, 0, false), FAST, 0);
        assertEquals(AssessmentLevel.INSUFFICIENT_DATA, repeated.level());
        assertTrue(repeated.score().isEmpty());
        assertTrue(repeated.reasons().contains(FatigueAssessment.Reason.DIRECT_EAR_WARNING));
        assertTrue(observe(80, 0, true, true, true, 0, 0, 0, 0, 0, FAST, 0).score().isEmpty());
        var nominal = engine.observe(new FatigueAssessmentEngine.Observation(detection(200, true, true, 0, 0, 0, 0),
                pose(0), false, ms(100), 0, ms(100), false), FAST, 0);
        assertTrue(nominal.score().isEmpty());
        var gap = observe(600, 400, true, true, true, 0, 0, 0, 0, 0, FAST, 0);
        assertTrue(gap.score().isEmpty());
        assertFalse(gap.notificationActive());
    }

    @Test
    void equivalentSourcePositionsProduceIdenticalReplay() {
        var replay = new FatigueAssessmentEngine(FAST);
        long previous = 0;
        for (long time : new long[] {0, 80, 175, 230, 400, 500, 650, 800, 900, 1030}) {
            long duration = ms(time - previous);
            var observation = new FatigueAssessmentEngine.Observation(
                    detection(time, true, time != 400, time > 800 ? 1500 : 0, 0, 0, time >= 500 ? 1 : 0),
                    time != 650 ? pose(0) : unavailable, time != 230, duration, 0, duration, false);
            assertEquals(engine.observe(observation, FAST, 0), replay.observe(observation, FAST, 0));
            previous = time;
        }
    }

    private FatigueAssessment observe(long time, long step, boolean eye, boolean mouth, boolean head,
                                      long closure, int blinks, int extended, int yawns, int nods,
                                      AssessmentSettings settings, long revision) {
        return engine.observe(new FatigueAssessmentEngine.Observation(
                detection(time, eye, mouth, closure, blinks, extended, yawns), head ? pose(nods) : unavailable,
                true, ms(step), 0, ms(step), false), settings, revision);
    }

    static MonitoringResult detection(long time, boolean eye, boolean mouth, long closure, int blinks,
                                      int extended, int yawns) {
        var settings = MonitoringSettings.defaults();
        var status = !eye ? DriverStatus.TRACKING_LOST : closure >= settings.warningMillis()
                ? DriverStatus.DROWSINESS_WARNING : closure >= settings.cautionMillis() ? DriverStatus.CAUTION
                : closure > 0 ? DriverStatus.EYES_CLOSED : DriverStatus.MONITORING;
        var empty = OptionalLong.empty();
        var eyes = new EyeEventStatistics(empty, empty, extended, empty, empty,
                blinks > 0 ? OptionalLong.of(400) : empty);
        var mar = new MouthMetrics(mouth ? MouthMetrics.Status.NORMAL : MouthMetrics.Status.UNAVAILABLE,
                mouth ? .3 : Double.NaN, 0, yawns, empty, empty);
        var fatigue = new FatigueMetrics(FatigueSettings.defaults(), mar, eyes, 0, 0, 0, 1, 1, 0, 0);
        return new MonitoringResult(status, new EyeMetrics(.30, .30, eye, ms(time)), closure, blinks, 0,
                10, settings, fatigue);
    }

    private static HeadPoseMetrics pose(int nods) {
        var relative = new PoseAngles(0, 35, 0);
        return new HeadPoseMetrics(HeadPoseSettings.defaults(),
                Optional.of(new HeadPoseEstimate(relative, .03, null)), Optional.of(relative),
                OrientationStatus.HEAD_TURNED_RIGHT, true, 2100, nods, 20, Optional.empty(), 0,
                PoseCalibrationResult.idle());
    }

    static AssessmentSettings config(AssessmentSettings.Weights weights, long window) {
        return new AssessmentSettings(weights, window, 100, .60, 25, 50, 75, 5, 100, 300, 500, true, true);
    }

    static long ms(long value) { return value * 1_000_000; }

    static double points(FatigueAssessment result, Indicator indicator) {
        return result.evidence().stream().filter(item -> item.indicator() == indicator).findFirst().orElseThrow().points();
    }
}
