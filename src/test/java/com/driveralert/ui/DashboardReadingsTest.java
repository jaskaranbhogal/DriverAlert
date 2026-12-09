package com.driveralert.ui;

import com.driveralert.model.AssessmentSettings;
import com.driveralert.model.DistractionReading;
import com.driveralert.model.DriverStatus;
import com.driveralert.model.FatigueAssessment;
import com.driveralert.model.GazeReading;
import com.driveralert.model.HeadPoseMetrics;
import com.driveralert.model.HeadPoseSettings;
import com.driveralert.model.MouthMetrics;
import com.driveralert.model.EyeMetrics;
import com.driveralert.model.MonitoringResult;
import com.driveralert.model.MonitoringSettings;
import com.driveralert.service.MonitoringService.Snapshot;
import com.driveralert.service.MonitoringService.State;
import com.driveralert.ui.DashboardReadings.Status;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.*;

class DashboardReadingsTest {
    @ParameterizedTest
    @CsvSource({
            "IDLE, IDLE", "CALIBRATING, CALIBRATING", "MONITORING, MONITORING",
            "EYES_CLOSED, EYES_CLOSED", "CAUTION, CAUTION", "DROWSINESS_WARNING, WARNING",
            "TRACKING_LOST, TRACKING_LOST", "ERROR, ERROR"
    })
    void mapsEveryDetectionStateWhileStreaming(DriverStatus detection, Status expected) {
        assertEquals(expected, DashboardReadings.status(State.RUNNING, detection, false));
    }

    @Test
    void lifecycleTakesPriorityOverDetectionWhenCameraIsInactive() {
        assertEquals(Status.STARTING, DashboardReadings.status(State.STARTING, DriverStatus.IDLE, false));
        assertEquals(Status.STOPPING, DashboardReadings.status(State.STOPPING, DriverStatus.IDLE, false));
        assertEquals(Status.ERROR, DashboardReadings.status(State.STARTING, DriverStatus.IDLE, true));
        assertEquals(Status.ERROR, DashboardReadings.status(State.FAILED, DriverStatus.ERROR, false));
    }

    @Test
    void limitedOrExpiredTrackingNeverGetsANormalBanner() {
        var detection = new MonitoringResult(DriverStatus.MONITORING, new EyeMetrics(.28, .28, true, 0),
                0, 0, 0, 24, MonitoringSettings.defaults());
        var pose = HeadPoseMetrics.empty(HeadPoseSettings.defaults());
        var fatigue = FatigueAssessment.idle(AssessmentSettings.defaults(), 0);
        assertEquals(Status.LIMITED_TRACKING, DashboardReadings.liveStatus(State.RUNNING, detection,
                false, false, false, pose, fatigue, DistractionReading.empty(0)));
        assertEquals(Status.TRACKING_LOST, DashboardReadings.liveStatus(State.RUNNING, detection,
                false, true, false, pose, fatigue, DistractionReading.empty(0)));
        assertEquals(DashboardReadings.Tone.NEUTRAL, DashboardReadings.eyes(detection, false).tone());
        assertEquals(DashboardReadings.Tone.NEUTRAL, DashboardReadings.head(pose, true).tone());
    }

    @Test
    void liveIndicatorsShowYawnCandidatesAndWarningsAtTheRightSeverity() {
        var detection = new MonitoringResult(DriverStatus.DROWSINESS_WARNING, new EyeMetrics(.1, .1, true, 0),
                2500, 0, 1, 24, MonitoringSettings.defaults());
        var pose = HeadPoseMetrics.empty(HeadPoseSettings.defaults());
        var fatigue = FatigueAssessment.idle(AssessmentSettings.defaults(), 0);
        var distraction = new DistractionReading(DistractionReading.State.EXPERIMENTAL_WARNING,
                GazeReading.unavailable(GazeReading.Calibration.defaults()), DistractionReading.PhoneState.UNAVAILABLE,
                null, 90.0, 0, 0, 0, 100, 0, 0, 0, 1, 1, 1, 0, 1, 0, 0, 1, true, 0, 0);
        assertEquals(Status.WARNING, DashboardReadings.liveStatus(State.RUNNING, detection,
                false, false, false, pose, fatigue, distraction));
        assertEquals(Status.DISTRACTION_WARNING, DashboardReadings.liveStatus(State.RUNNING, detection.trackingLost(),
                false, false, false, pose, fatigue, distraction));
        assertEquals(DashboardReadings.Tone.WARNING, DashboardReadings.eyes(detection, true).tone());
        assertEquals("Possible yawn", DashboardReadings.mouth(MouthMetrics.Status.POSSIBLE_YAWN, true).label());
        assertEquals(DashboardReadings.Tone.CAUTION,
                DashboardReadings.mouth(MouthMetrics.Status.SUSTAINED_WIDE_OPENING, true).tone());
        assertEquals("Unavailable", DashboardReadings.mouth(MouthMetrics.Status.NORMAL, false).label());
    }

    @Test
    void distinguishesUnavailableMeasurementsFromMeasuredZero() {
        assertEquals("0.000", DashboardReadings.ear(true, 0));
        assertEquals("0.247", DashboardReadings.ear(true, 0.2468));
        assertEquals("—", DashboardReadings.ear(false, Double.NaN));
        assertEquals("—", DashboardReadings.fps(true, 0));
        assertEquals("—", DashboardReadings.fps(false, 24));
        assertEquals("24.0 fps", DashboardReadings.fps(true, 24));
    }

    @Test
    void newSessionsResetTheClockAfterStopOrFailure() {
        var readings = new DashboardReadings();
        assertEquals(-1, readings.seconds(State.IDLE, 0));
        readings.begin(-TimeUnit.SECONDS.toNanos(61));
        assertEquals("01:01", DashboardReadings.duration(readings.seconds(State.RUNNING, 0)));
        assertEquals("—", DashboardReadings.duration(readings.seconds(State.STOPPING, 0)));

        readings.begin(7);
        assertEquals("00:00", DashboardReadings.duration(readings.seconds(State.STARTING, 7)));
        assertEquals(2, readings.seconds(State.RUNNING, TimeUnit.SECONDS.toNanos(2) + 7));
        assertEquals(-1, readings.seconds(State.FAILED, TimeUnit.SECONDS.toNanos(3)));
        readings.begin(TimeUnit.SECONDS.toNanos(4));
        assertEquals(0, readings.seconds(State.RUNNING, TimeUnit.SECONDS.toNanos(4)));
    }

    @Test
    void anAgingWarningClearsMeasurementsButKeepsSessionEventTotals() {
        var settings = MonitoringSettings.defaults();
        var warning = new MonitoringResult(DriverStatus.DROWSINESS_WARNING, new EyeMetrics(0.1, 0.1, true, 0),
                2100, 4, 1, 28, settings);
        var snapshot = new Snapshot(State.RUNNING, "Tracking", 68, 28, "", null, 0, warning);
        long deadline = TimeUnit.MILLISECONDS.toNanos(settings.maximumObservationGapMillis());

        assertSame(warning, DashboardReadings.effectiveDetection(snapshot, deadline));
        var expired = DashboardReadings.effectiveDetection(snapshot, deadline + 1);
        assertEquals(DriverStatus.TRACKING_LOST, expired.status());
        assertFalse(expired.eyeMetrics().trackingValid());
        assertEquals(0, expired.eyeClosureMillis());
        assertEquals(4, expired.blinkCount());
        assertEquals(1, expired.warningCount());
    }

    @Test
    void expiredCameraClearsWarningEvenWithALongerObservationDeadline() {
        var settings = new MonitoringSettings(0.20, 0.23, 60, 500, 1000, 2000, 5000);
        var warning = new MonitoringResult(DriverStatus.DROWSINESS_WARNING, new EyeMetrics(0.1, 0.1, true, 0),
                2100, 0, 1, 28, settings);
        var snapshot = new Snapshot(State.RUNNING, "Tracking", 68, 28, "", null, 0, warning);
        long now = TimeUnit.SECONDS.toNanos(3);
        assertFalse(snapshot.isDetectionStale(now));
        assertEquals(DriverStatus.TRACKING_LOST, DashboardReadings.effectiveDetection(snapshot, now).status());
    }
}
