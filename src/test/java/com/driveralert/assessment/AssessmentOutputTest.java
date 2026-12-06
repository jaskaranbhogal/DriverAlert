package com.driveralert.assessment;

import com.driveralert.capture.InputSource;
import com.driveralert.detection.CalibrationService;
import com.driveralert.model.*;
import com.driveralert.model.AssessmentEvidence.Availability;
import com.driveralert.model.AssessmentEvidence.Indicator;
import com.driveralert.service.MonitoringService;
import com.driveralert.ui.EarHistory;
import java.util.List;
import java.util.OptionalDouble;
import org.junit.jupiter.api.Test;

import static com.driveralert.assessment.FatigueAssessmentEngineTest.*;
import static org.junit.jupiter.api.Assertions.*;

class AssessmentOutputTest {
    private final AssessmentSettings settings = config(AssessmentSettings.defaults().weights(), 1000);

    @Test
    void alertsHonorPriorityCooldownAndEpisodeBoundaries() {
        var coordinator = new AlertCoordinator();
        coordinator.observe(AssessmentLevel.HIGH, AssessmentLevel.HIGH, DriverStatus.DROWSINESS_WARNING, 0, settings);
        assertEquals(0, coordinator.count());
        assertEquals(AlertCoordinator.Signal.DIRECT_EAR, AlertCoordinator.signal(DriverStatus.DROWSINESS_WARNING,
                result(AssessmentLevel.INSUFFICIENT_DATA, Double.NaN, 0, false)));
        coordinator.observe(AssessmentLevel.HIGH, AssessmentLevel.HIGH, DriverStatus.MONITORING, ms(100), settings);
        assertEquals(1, coordinator.count());
        assertTrue(coordinator.active());
        assertEquals(AlertCoordinator.Signal.COMBINED, AlertCoordinator.signal(DriverStatus.MONITORING,
                result(AssessmentLevel.HIGH, 55, 1, true)));
        var quietDefaults = FatigueAssessment.idle(AssessmentSettings.defaults(), 0);
        assertEquals(AlertCoordinator.Signal.SILENT, AlertCoordinator.signal(DriverStatus.MONITORING,
                new FatigueAssessment(quietDefaults.settings(), AssessmentLevel.HIGH, OptionalDouble.of(55),
                        55, 100, 55, List.of(), List.of(), 0, 0, 1, true)));
        coordinator.observe(AssessmentLevel.CRITICAL, AssessmentLevel.CRITICAL, DriverStatus.DROWSINESS_WARNING, ms(200), settings);
        assertFalse(coordinator.active());
        coordinator.observe(AssessmentLevel.CRITICAL, AssessmentLevel.CRITICAL, DriverStatus.MONITORING, ms(700), settings);
        assertEquals(1, coordinator.count());
        assertFalse(coordinator.active());
        coordinator.observe(AssessmentLevel.INSUFFICIENT_DATA, AssessmentLevel.INSUFFICIENT_DATA, DriverStatus.TRACKING_LOST, ms(750), settings);
        assertFalse(coordinator.active());
        coordinator.observe(AssessmentLevel.HIGH, AssessmentLevel.ELEVATED, DriverStatus.MONITORING, ms(775), settings);
        assertEquals(1, coordinator.count());
        coordinator.observe(AssessmentLevel.HIGH, AssessmentLevel.HIGH, DriverStatus.MONITORING, ms(800), settings);
        assertEquals(2, coordinator.count());
        coordinator.observe(AssessmentLevel.LOW, AssessmentLevel.LOW, DriverStatus.MONITORING, ms(900), settings);
        coordinator.observe(AssessmentLevel.HIGH, AssessmentLevel.HIGH, DriverStatus.MONITORING, ms(1000), settings);
        assertEquals(2, coordinator.count());
        assertFalse(coordinator.active());
    }

    @Test
    void staleAssessmentClearsScoreAndNotificationAndHistoryRecordsGaps() {
        var assessed = result(AssessmentLevel.HIGH, 62, 2, true);
        var snapshot = new MonitoringService.Snapshot(MonitoringService.State.RUNNING, "Tracking", 68, 10, "",
                null, ms(1000), detection(500, true, true, 0, 0, 0, 0), InputSource.webcam(),
                DetectionProfile.defaults(), CalibrationService.Progress.idle(), HeadPoseMetrics.empty(HeadPoseSettings.defaults()),
                assessed);
        assertEquals(62, snapshot.assessmentAt(ms(1250)).score().orElseThrow());
        var expired = snapshot.assessmentAt(ms(1251));
        assertEquals(AssessmentLevel.INSUFFICIENT_DATA, expired.level());
        assertTrue(expired.score().isEmpty());
        assertTrue(expired.evidence().isEmpty());
        assertEquals(2, expired.notifications());
        assertFalse(expired.notificationActive());
        assertEquals(AlertCoordinator.Signal.SILENT, AlertCoordinator.signal(DriverStatus.TRACKING_LOST, expired));
        var history = new EarHistory();
        history.observe(ms(500), 62, 250);
        history.observe(ms(600), expired.score().orElse(Double.NaN), 250);
        history.observe(ms(700), 40, 250);
        assertEquals(2, history.points().size());
        assertTrue(history.points().getLast().startsSegment());
        for (int i = 1; i <= 900; i++) {
            history.observe(ms(700 + i * 100L), 35, 250);
        }
        assertEquals(451, history.points().size());
    }

    @Test
    void sessionAggregatesUseReliableTimeAndOnlyFullScores() {
        var stats = new AssessmentSessionStatistics(settings);
        stats.observe(result(AssessmentLevel.LOW, 10, 0, false), 0, false);
        stats.observe(result(AssessmentLevel.ELEVATED, 40, 0, false), ms(150), false);
        stats.observe(result(AssessmentLevel.HIGH, 60, 1, true), ms(50), false);
        stats.observe(result(AssessmentLevel.INSUFFICIENT_DATA, Double.NaN, 1, false), ms(100), false);
        stats.observe(result(AssessmentLevel.LOW, 15, 1, false), ms(120), false);
        stats.observe(result(AssessmentLevel.HIGH, 55, 2, true), 0, true);
        var completed = stats.finish(ms(500), true, 3);
        assertEquals(17.5, completed.averageScore().orElseThrow());
        assertEquals(60, completed.maximumScore().orElseThrow());
        assertEquals(.4, completed.fullCoverage());
        assertEquals(120, completed.insufficientMillis());
        assertEquals(100, completed.levelMillis().get(AssessmentLevel.HIGH));
        assertEquals(2, completed.combinedNotifications());
        assertEquals(3, completed.directEarWarnings());
        assertEquals(List.of(Indicator.SUSTAINED_CLOSURE), completed.dominantIndicators());
    }

    private FatigueAssessment result(AssessmentLevel level, double score, int episode, boolean active) {
        boolean full = Double.isFinite(score);
        var item = new AssessmentEvidence(Indicator.SUSTAINED_CLOSURE, 100, full ? score : 0,
                full ? Availability.AVAILABLE : Availability.TRACKING_UNAVAILABLE, full ? 1 : 0, List.of());
        return new FatigueAssessment(settings, level, full ? OptionalDouble.of(score) : OptionalDouble.empty(),
                full ? score : 0, full ? 100 : 0, full ? score : 100, List.of(item), List.of(), ms(500),
                0, episode, active);
    }
}
