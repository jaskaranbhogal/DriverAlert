package com.driveralert.detection;

import com.driveralert.assessment.AlertCoordinator;
import com.driveralert.model.*;
import java.util.Optional;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class DistractionTest {
    private static final long MS = 1_000_000;
    private static final long GAP = 250 * MS;
    private static final DistractionSettings DEFAULTS = DistractionSettings.defaults();
    private static final VisionStatus VISION = new VisionStatus(VisionSettings.Provider.MODERN, "test", "",
            true, true, true, .93, 1000, 0);

    @Test
    void classifiesSignedGazeAndResetsOnInvalidSamples() {
        var gaze = new GazeTracker();
        assertEquals(GazeReading.Direction.FORWARD, gaze(gaze, 0, 0, 0).direction());
        assertEquals(GazeReading.Direction.LEFT, gaze(gaze, 150, .38, 0).direction());
        assertEquals(GazeReading.Direction.UNAVAILABLE, gaze.observe(GazeTracker.Action.NONE, null,
                null, .9, 200 * MS, GAP, DEFAULTS).direction());
        assertEquals(GazeReading.Direction.RIGHT, gaze(gaze, 250, -.32, 0).direction());
        assertEquals(GazeReading.Direction.UP, gaze(gaze, 600, 0, -.22).direction());
        assertEquals(GazeReading.Direction.DOWN, gaze(gaze, 900, 0, .23).direction());
        assertEquals(GazeReading.Direction.UNAVAILABLE, gaze(gaze, 900, 0, .23).direction());
    }

    @Test
    void calibratesMedianForwardPoseAndRetainsItOnFailure() {
        var gaze = new GazeTracker();
        gaze.observe(GazeTracker.Action.START, new Point2D(.18, .04), null, .9, 0, GAP, DEFAULTS);
        for (int time = 100; time <= 2000; time += 100) gaze(gaze, time, .18, .04);
        var calibrated = gaze(gaze, 2100, .18, .04);
        assertEquals(GazeReading.CalibrationState.CALIBRATED, calibrated.calibration().state());
        assertEquals(GazeReading.Direction.FORWARD, calibrated.direction());
        gaze.observe(GazeTracker.Action.START, null, null, .9, 2200 * MS, GAP, DEFAULTS);
        var failed = gaze.observe(GazeTracker.Action.NONE, null, null, .9, 4200 * MS, GAP, DEFAULTS);
        assertEquals(GazeReading.CalibrationState.FAILED, failed.calibration().state());
        assertEquals(.18, failed.calibration().neutralX());
    }

    @Test
    void phoneAloneCannotAddDistractionPoints() {
        var detector = new DistractionTracker();
        DistractionReading observed = null;
        for (int time = 0; time <= 3000; time += 100) {
            observed = sample(detector, time, new Point2D(0, 0), .83, true, true, false);
        }
        assertEquals(DistractionReading.PhoneState.SUSTAINED, observed.phone());
        assertEquals(1, observed.phoneEvents());
        assertEquals(0, observed.relatedEvents());
        assertEquals(0, observed.score());
        assertFalse(observed.warningActive());
    }

    @Test
    void sustainedPhoneRequiresFreshInferenceAndCountsSupportedEpisodeOnce() {
        var detector = new DistractionTracker();
        for (int time = 0; time < 1400; time += 100) {
            var current = sample(detector, time, new Point2D(0, .3), .9, true, time == 0, true);
            assertEquals(0, current.phoneEvents());
        }
        DistractionReading observed = null;
        for (int time = 1400; time <= 4000; time += 100) {
            observed = sample(detector, time, new Point2D(0, .3), .88, true, time % 400 == 200, true);
        }
        assertEquals(1, observed.gazeEvents());
        assertEquals(1, observed.downEvents());
        assertEquals(1, observed.orientationEvents());
        assertEquals(1, observed.phoneEvents());
        assertEquals(1, observed.relatedEvents());
        assertEquals(100, observed.score());
        assertTrue(observed.warningActive());
        assertEquals(1, observed.warnings());
        var invalid = sample(detector, 4100, null, null, false, false, false);
        assertNull(invalid.score());
        assertFalse(invalid.warningActive());
        assertEquals(1, invalid.relatedEvents());
    }

    @Test
    void missingGazeKeepsFullScoreUnavailableAndDoesNotInventDistraction() {
        var detector = new DistractionTracker();
        var partial = sample(detector, 0, null, null, true, true, false);
        assertEquals(55, partial.availableWeight());
        assertNull(partial.score());
        assertEquals(DistractionReading.State.INSUFFICIENT_EVIDENCE, partial.state());
        assertFalse(partial.warningActive());
    }

    @Test
    void directEarAndCombinedFatiguePreemptDistraction() {
        var detector = new DistractionTracker();
        DistractionReading state = null;
        for (int time = 0; time <= 4000; time += 100) {
            state = sample(detector, time, new Point2D(.4, .3), .88, true, true, true);
        }
        var fatigue = FatigueAssessment.idle(AssessmentSettings.defaults(), 0);
        assertEquals(AlertCoordinator.Signal.DIRECT_EAR,
                AlertCoordinator.signal(DriverStatus.DROWSINESS_WARNING, fatigue, state, true));
        var fatigueAudio = new AssessmentSettings(fatigue.settings().weights(), 60_000, 10_000, .7,
                25, 50, 75, 5, 1000, 3000, 30_000, true, true);
        var concurrent = new FatigueAssessment(fatigueAudio, AssessmentLevel.HIGH, java.util.OptionalDouble.of(60),
                60, 100, 60, java.util.List.of(), java.util.List.of(), 0, 0, 1, true);
        assertEquals(AlertCoordinator.Signal.COMBINED,
                AlertCoordinator.signal(DriverStatus.MONITORING, concurrent, state, true));
        assertEquals(AlertCoordinator.Signal.DISTRACTION,
                AlertCoordinator.signal(DriverStatus.MONITORING, fatigue, state, true));
        assertEquals(AlertCoordinator.Signal.SILENT,
                AlertCoordinator.signal(DriverStatus.MONITORING, fatigue, state, false));
    }

    private static GazeReading gaze(GazeTracker tracker, long time, double x, double y) {
        return tracker.observe(GazeTracker.Action.NONE, new Point2D(x, y), null, .9, time * MS, GAP, DEFAULTS);
    }

    private static DistractionReading sample(DistractionTracker tracker, int time, Point2D iris, Double phone,
                                            boolean object, boolean fresh, boolean turned) {
        var pose = new HeadPoseMetrics(HeadPoseSettings.defaults(), Optional.empty(), Optional.of(PoseAngles.ZERO),
                turned ? OrientationStatus.HEAD_TURNED_LEFT : OrientationStatus.NEUTRAL,
                turned, 0, 0, 0, Optional.empty(), 0, PoseCalibrationResult.idle());
        return tracker.observe(new DistractionTracker.Input(iris, phone, object, fresh, GazeTracker.Action.NONE, VISION),
                pose, time * MS, true, GAP, DEFAULTS);
    }
}
