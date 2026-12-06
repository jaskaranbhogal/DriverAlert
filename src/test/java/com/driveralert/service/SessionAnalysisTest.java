package com.driveralert.service;

import com.driveralert.detection.CalibrationService;
import com.driveralert.model.DetectionProfile;
import com.driveralert.model.DriverStatus;
import com.driveralert.model.EyeMetrics;
import com.driveralert.service.SessionAnalysis.Action;
import com.driveralert.service.SessionAnalysis.Control;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class SessionAnalysisTest {
    private final DetectionProfile defaults = DetectionProfile.defaults();
    private final Control initial = new Control(defaults, Action.APPLY);
    private final SessionAnalysis analysis = new SessionAnalysis(defaults);

    @Test
    void calibrationSuppressesAlertsPreservesCompletedCountsAndAppliesPersonalization() {
        observe(initial, 0, .35);
        observe(initial, 10, .10);
        assertEquals(1, observe(initial, 100, .35).detection().blinkCount());
        for (int t = 200; t <= 2_200; t += 200) {
            observe(initial, t, .10);
        }
        assertEquals(1, observe(initial, 2_250, .10).detection().warningCount());

        var request = new Control(defaults, Action.CALIBRATE);
        for (int t = 2_300; t < 7_300; t += 100) {
            var reading = observe(request, t, t < 2_700 ? .02 : .32);
            assertEquals(DriverStatus.CALIBRATING, reading.detection().status());
            assertEquals(1, reading.detection().warningCount());
            assertEquals(0, reading.detection().eyeClosureMillis());
        }
        var calibrated = observe(request, 7_300, .32);
        assertEquals(CalibrationService.State.SUCCEEDED, calibrated.calibration().state());
        assertEquals(.224, calibrated.detection().settings().closureThreshold(), 1e-12);
        var selected = new Control(calibrated.profile(), Action.APPLY);
        var resumed = observe(selected, 7_400, .10);
        assertEquals(DriverStatus.EYES_CLOSED, resumed.detection().status());
        assertEquals(0, resumed.detection().eyeClosureMillis());
        assertEquals(1, resumed.detection().blinkCount());
        assertEquals(1, resumed.detection().warningCount());

        var repeat = new Control(calibrated.profile(), Action.CALIBRATE);
        SessionAnalysis.Reading second = null;
        for (int t = 8_000; t <= 13_000; t += 100) {
            second = observe(repeat, t, .40);
        }
        assertNotNull(second);
        assertEquals(.40, second.profile().baselineEar(), 1e-12);
        assertEquals(.28, second.detection().settings().closureThreshold(), 1e-12);
    }

    @Test
    void cancellationAndRetryDiscardOldSamplesAndKeepThePreviousProfile() {
        var begin = new Control(defaults, Action.CALIBRATE);
        observe(begin, 0, .40);
        observe(begin, 100, .40);
        var canceled = observe(new Control(defaults, Action.CANCEL), 150, .32);
        assertEquals(CalibrationService.State.CANCELED, canceled.calibration().state());
        assertEquals(DriverStatus.MONITORING, canceled.detection().status());

        var retry = new Control(defaults, Action.CALIBRATE);
        assertEquals(1, observe(retry, 300, .50).calibration().samples());
        var failed = observe(retry, 5_400, Double.NaN);
        assertEquals(CalibrationService.State.FAILED, failed.calibration().state());
        assertEquals(defaults, failed.profile());
        assertEquals(DriverStatus.MONITORING, observe(retry, 5_500, .32).detection().status());
    }

    @Test
    void changingThresholdsBreaksClosureAndUnfinishedBlinks() {
        observe(initial, 0, .33);
        observe(initial, 50, .12);
        var custom = defaults.edited(DetectionProfile.Mode.MANUAL, .25, .28, 10, 600, 800);
        var changed = new Control(custom, Action.APPLY);
        var open = observe(changed, 150, .35).detection();
        assertEquals(DriverStatus.MONITORING, open.status());
        assertEquals(0, open.blinkCount());
        assertEquals(.275, open.settings().closureThreshold(), 1e-12);
        assertEquals(600, open.settings().cautionMillis());

        observe(changed, 200, .10);
        observe(changed, 400, .10);
        var reset = observe(new Control(defaults, Action.APPLY), 600, .10).detection();
        assertEquals(0, reset.eyeClosureMillis());
        assertEquals(0, reset.warningCount());
        assertEquals(defaults.effective(), reset.settings());
    }

    @Test
    void processingDelaysDoNotAdvanceRecordedEyeClosure() {
        var profile = defaults.edited(DetectionProfile.Mode.DEFAULT, 0, 0, 0, 650, 1_050);
        var control = new Control(profile, Action.APPLY);
        assertEquals(DriverStatus.MONITORING, analysis.observe(control, new EyeMetrics(.4, .4, true, 0),
                8, 20_000_000_000L).detection().status());
        for (int media = 200; media <= 1_400; media += 200) {
            long observation = media * 1_000_000L;
            long wall = 20_000_000_000L + observation * 10;
            var result = analysis.observe(control, new EyeMetrics(.10, .10, true, observation), 8, wall).detection();
            int elapsed = media - 200;
            assertEquals(elapsed, result.eyeClosureMillis());
            var expected = elapsed >= 1_050 ? DriverStatus.DROWSINESS_WARNING
                    : elapsed >= 650 ? DriverStatus.CAUTION : DriverStatus.EYES_CLOSED;
            assertEquals(expected, result.status());
            assertEquals(elapsed >= 1_050 ? 1 : 0, result.warningCount());
        }
    }

    private SessionAnalysis.Reading observe(Control control, long millis, double ear) {
        long now = millis * 1_000_000;
        return analysis.observe(control, new EyeMetrics(ear, ear, true, now), 20, now);
    }
}
