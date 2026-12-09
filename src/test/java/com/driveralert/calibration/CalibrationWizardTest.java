package com.driveralert.calibration;

import com.driveralert.calibration.CalibrationProfile.Step;
import com.driveralert.calibration.CalibrationWizard.Outcome;
import com.driveralert.calibration.CalibrationWizard.State;
import com.driveralert.model.DistractionSettings;
import com.driveralert.model.EyeMetrics;
import com.driveralert.model.HeadPoseEstimate;
import com.driveralert.model.HeadPoseSettings;
import com.driveralert.model.Point2D;
import com.driveralert.model.PoseAngles;
import com.driveralert.model.VisionSettings.Provider;
import java.util.Map;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class CalibrationWizardTest {
    private final PoseAngles neutral = new PoseAngles(6, 4, 2);
    private final Point2D forward = new Point2D(.05, -.03);
    private long time;
    private CalibrationWizard wizard;
    private CalibrationProfile profile;

    @Test
    void acceptsAllFourStepsInOrder() {
        begin(Provider.MODERN, null);
        capture(Step.EYES, 51, .36, .08);
        assertEquals(.36, profile.eyes().baseline(), 1e-9);

        wizard.next();
        capture(Step.MOUTH, 9, .36, .08);
        assertEquals(State.READY, wizard.status().state());
        assertEquals(1 / 3.0, wizard.status().progress());
        capture(Step.MOUTH, 9, .36, .40);
        assertEquals(State.READY, wizard.status().state());
        capture(Step.MOUTH, 9, .36, .72);
        assertTrue(profile.mouth().thresholds().wide() > profile.mouth().thresholds().open());

        wizard.next();
        capture(Step.POSE, 51, .36, .08);
        assertEquals(neutral, profile.pose().neutral());
        wizard.next();
        capture(Step.GAZE, 21, .36, .08);
        assertEquals(forward, profile.gaze().neutral());
        wizard.next();
        assertEquals(State.COMPLETE, wizard.status().state());
        assertEquals(Map.of(Step.EYES, Outcome.CALIBRATED, Step.MOUTH, Outcome.CALIBRATED,
                Step.POSE, Outcome.CALIBRATED, Step.GAZE, Outcome.CALIBRATED), wizard.status().outcomes());
    }

    @Test
    void failedCaptureRetainsPreviousBaselineAndCanRetry() {
        begin(Provider.MODERN, Step.EYES);
        var prior = new CalibrationProfile.Eye(.40, "2026-12-08T02:00:00Z");
        profile = profile.withEyes(prior);
        capture(Step.EYES, 51, .05, .08);
        assertEquals(State.FAILED, wizard.status().state());
        assertSame(prior, profile.eyes());
        capture(Step.EYES, 51, .32, .08);
        assertEquals(State.SUCCEEDED, wizard.status().state());
        assertEquals(.32, profile.eyes().baseline(), 1e-9);
    }

    @Test
    void rejectsOverlappingMouthStagesAndTimesOutMissingSamples() {
        begin(Provider.MODERN, Step.MOUTH);
        for (int stage = 0; stage < 3; stage++) capture(Step.MOUTH, 9, .36, .40);
        assertEquals(State.FAILED, wizard.status().state());
        assertNull(profile.mouth());
        capture(Step.MOUTH, 81, .36, Double.NaN);
        assertEquals(State.FAILED, wizard.status().state());
        assertFalse(wizard.status().tracking());
    }

    @Test
    void skipAndCancelKeepAcceptedStepsAndIgnoreLateFrames() {
        begin(Provider.MODERN, null);
        wizard.capture();
        frame(.36, .08, true, false);
        wizard.skip();
        assertEquals(Outcome.SKIPPED, wizard.status().outcomes().get(Step.EYES));
        wizard.skip();
        capture(Step.POSE, 51, .36, .08);
        wizard.next();
        wizard.capture();
        wizard.cancel();
        frame(.36, .08, true, false);
        assertEquals(State.CANCELED, wizard.status().state());
        assertNull(profile.gaze());
        assertEquals(neutral, profile.pose().neutral());
        assertEquals(Outcome.CALIBRATED, wizard.status().outcomes().get(Step.POSE));
    }

    @Test
    void legacyCannotCollectGaze() {
        begin(Provider.LEGACY, Step.GAZE);
        assertEquals(State.UNSUPPORTED, wizard.status().state());
        wizard.capture();
        assertEquals(State.UNSUPPORTED, wizard.status().state());
        wizard.next();
        assertEquals(Outcome.UNAVAILABLE, wizard.status().outcomes().get(Step.GAZE));
        assertNull(profile.gaze());
    }

    @Test
    void interruptsCaptureWhenTrackingChangesSubjects() {
        begin(Provider.MODERN, Step.POSE);
        capture(Step.POSE, 25, .36, .08);
        frame(.36, .08, true, true);
        assertEquals(State.FAILED, wizard.status().state());
        assertNull(profile.pose());
    }

    @Test
    void unreliableFramesCannotCalibratePoseOrGaze() {
        for (var step : new Step[] {Step.POSE, Step.GAZE}) {
            begin(Provider.MODERN, step);
            wizard.capture();
            for (int i = 0; i < 51; i++) frame(.36, .08, false, false);
            assertEquals(State.FAILED, wizard.status().state());
            assertFalse(profile.has(step));
        }
    }

    private void begin(Provider provider, Step step) {
        wizard = new CalibrationWizard(provider, step);
        profile = new CalibrationProfile(provider, "test model", null, null, null, null);
    }

    private void capture(Step step, int frames, double ear, double mar) {
        assertEquals(step, wizard.status().step());
        wizard.capture();
        for (int i = 0; i < frames; i++) frame(ear, mar, true, false);
    }

    private void frame(double ear, double mar, boolean reliable, boolean subjectChanged) {
        time += 100_000_000;
        profile = wizard.observe(profile, new EyeMetrics(ear, ear, true, time), mar,
                new HeadPoseEstimate(neutral, .02, null), forward, .95, time, reliable, subjectChanged,
                250, HeadPoseSettings.defaults(), DistractionSettings.defaults());
    }
}
