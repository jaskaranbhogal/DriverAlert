package com.driveralert.assessment;

import com.driveralert.assessment.EvidenceWindow.Events;
import com.driveralert.model.AssessmentEvidence;
import com.driveralert.model.AssessmentLevel;
import com.driveralert.model.AssessmentSettings;
import com.driveralert.model.DriverStatus;
import com.driveralert.model.FatigueAssessment;
import com.driveralert.model.FatigueAssessment.Reason;
import com.driveralert.model.HeadPoseMetrics;
import com.driveralert.model.MonitoringResult;
import com.driveralert.model.MouthMetrics;
import com.driveralert.model.PoseCalibrationResult;
import com.driveralert.model.SessionAssessmentStatistics;
import java.util.ArrayList;
import java.util.List;
import java.util.OptionalDouble;
import java.util.concurrent.TimeUnit;

/** Consumes one observation per worker frame. All temporal decisions use source time. */
public final class FatigueAssessmentEngine {
    public record Observation(MonitoringResult detection, HeadPoseMetrics pose, boolean reliableTiming,
                              long validEyeNanos, long closedEyeNanos, long validMouthNanos,
                              boolean poseCalibrationFrame) {}

    private final AssessmentStateMachine state = new AssessmentStateMachine();
    private final AlertCoordinator alerts = new AlertCoordinator();
    private final AssessmentSessionStatistics totals;
    private AssessmentSettings settings;
    private EvidenceWindow window;
    private long revision = Long.MIN_VALUE;
    private long segment;
    private long previousTime;
    private boolean seen;
    private boolean previousReliable;
    private boolean previousEye;
    private boolean previousMouth;
    private boolean previousPose;
    private boolean calibrating;
    private boolean previouslyScored;
    private int previousBlinks;
    private int previousExtended;
    private int previousYawns;
    private int previousNods;
    private boolean activeExtended;
    private long activeExtendedTime;

    public FatigueAssessmentEngine(AssessmentSettings settings) {
        this.settings = settings;
        totals = new AssessmentSessionStatistics(settings);
    }

    public FatigueAssessment observe(Observation observation, AssessmentSettings configured, long configurationRevision) {
        var detection = observation.detection();
        var pose = observation.pose();
        long time = detection.eyeMetrics().timestampNanos();
        long gap = time - previousTime;
        long maxGap = TimeUnit.MILLISECONDS.toNanos(detection.settings().maximumObservationGapMillis());
        boolean ordered = !seen || gap > 0;
        boolean reliable = ordered && observation.reliableTiming();
        boolean neighbor = seen && reliable && previousReliable && gap <= maxGap;
        boolean calibration = detection.status() == DriverStatus.CALIBRATING || observation.poseCalibrationFrame()
                || pose.calibration().state() == PoseCalibrationResult.State.COLLECTING;
        boolean changed = configurationRevision != revision || !settings.equals(configured) || calibration != calibrating;
        settings = configured;
        revision = configurationRevision;
        calibrating = calibration;
        if (window == null || changed) {
            window = new EvidenceWindow(ordered ? time : previousTime, TimeUnit.MILLISECONDS.toNanos(settings.windowMillis()));
            activeExtended = false;
        }
        if (changed || !neighbor || calibration) {
            breakContinuity();
        }

        var fatigue = detection.fatigue();
        boolean eye = reliable && !calibration && detection.eyeMetrics().trackingValid()
                && detection.status() != DriverStatus.TRACKING_LOST;
        boolean mouth = reliable && !calibration && fatigue.mouth().status() != MouthMetrics.Status.UNAVAILABLE;
        boolean head = reliable && !calibration && pose.relative().isPresent() && pose.estimate().isPresent();
        boolean eventsAllowed = neighbor && !changed;
        boolean blink = eventsAllowed && eye && detection.blinkCount() > previousBlinks
                && fatigue.eyeEvents().lastCompletedBlinkMillis().isPresent();
        var events = new Events(blink ? 1 : 0, blink ? fatigue.eyeEvents().lastCompletedBlinkMillis().getAsLong() : 0,
                eye && eventsAllowed && fatigue.eyeEvents().extendedClosures() > previousExtended ? 1 : 0,
                mouth && eventsAllowed && fatigue.mouth().potentialYawns() > previousYawns ? 1 : 0,
                head && eventsAllowed && pose.potentialNods() > previousNods ? 1 : 0);
        previousBlinks = detection.blinkCount();
        previousExtended = fatigue.eyeEvents().extendedClosures();
        previousYawns = fatigue.mouth().potentialYawns();
        previousNods = pose.potentialNods();

        int channels = 0;
        if (neighbor && !changed && !calibration) {
            if (eye && previousEye && observation.validEyeNanos() == gap) {
                channels |= EvidenceWindow.EYES;
                if (observation.closedEyeNanos() == gap) channels |= EvidenceWindow.CLOSED;
            }
            if (mouth && previousMouth && observation.validMouthNanos() == gap) channels |= EvidenceWindow.MOUTH;
            if (head && previousPose) channels |= EvidenceWindow.POSE;
        }
        if (ordered) {
            window.advance(time, gap, channels, events);
            previousTime = time;
        }
        previousReliable = reliable;
        previousEye = eye;
        previousMouth = mouth;
        previousPose = head;
        seen = true;

        if (!neighbor || !eye || detection.eyeClosureMillis() <= detection.settings().maximumBlinkMillis()) {
            activeExtended = false;
        } else if (events.extended() > 0) {
            activeExtended = true;
            activeExtendedTime = time;
        }
        boolean overlap = activeExtended && time - activeExtendedTime < TimeUnit.MILLISECONDS.toNanos(settings.windowMillis());
        var evidence = FatigueScoreCalculator.calculate(settings, detection, window, eye, mouth, head, overlap);
        var result = assess(detection, evidence, calibration, eye || mouth || head, time);
        previouslyScored = result.score().isPresent();
        totals.observe(result, neighbor ? gap : 0, changed);
        return result;
    }

    private FatigueAssessment assess(MonitoringResult detection, List<AssessmentEvidence> evidence,
                                     boolean calibration, boolean tracking, long time) {
        double points = 0;
        double weight = 0;
        double unresolved = 0;
        for (var item : evidence) {
            if (item.available()) {
                points += item.points();
                weight += item.weight();
            } else {
                unresolved += item.weight();
            }
        }
        points = Math.clamp(points, 0, 100);
        boolean full = unresolved == 0 && !calibration;
        var reasons = new ArrayList<Reason>();
        if (detection.status() == DriverStatus.CAUTION) reasons.add(Reason.EYE_CAUTION);
        if (detection.status() == DriverStatus.DROWSINESS_WARNING) reasons.add(Reason.DIRECT_EAR_WARNING);

        AssessmentLevel level;
        if (full) {
            level = state.observe(points, time, settings);
            if (state.pending()) reasons.add(Reason.TRANSITION_PENDING);
        } else {
            if (previouslyScored) breakContinuity();
            boolean warmup = tracking && evidence.stream().filter(item -> item.weight() > 0 && !item.available())
                    .anyMatch(item -> item.availability() == AssessmentEvidence.Availability.INSUFFICIENT_COVERAGE
                            && window.elapsed() < TimeUnit.MILLISECONDS.toNanos(warmupMillis(item, detection)));
            level = calibration ? AssessmentLevel.CALIBRATING
                    : warmup ? AssessmentLevel.COLLECTING_DATA : AssessmentLevel.INSUFFICIENT_DATA;
            if (!calibration) reasons.add(warmup ? Reason.WINDOW_WARMUP : Reason.INCOMPLETE_EVIDENCE);
        }
        alerts.observe(level, full ? settings.band(points) : level, detection.status(), time, settings);
        return new FatigueAssessment(settings, level, full ? OptionalDouble.of(points) : OptionalDouble.empty(),
                points, Math.min(100, weight), Math.min(100, points + unresolved), evidence, reasons,
                time, segment, alerts.count(), alerts.active());
    }

    private long warmupMillis(AssessmentEvidence item, MonitoringResult detection) {
        return switch (item.indicator()) {
            case ROLLING_CLOSURE, YAWNING, BLINK_BEHAVIOR ->
                    Math.max(settings.minimumValidMillis(), detection.fatigue().settings().minimumValidMillis());
            default -> settings.minimumValidMillis();
        };
    }

    private void breakContinuity() {
        state.reset();
        alerts.breakEpisode();
        segment++;
        previouslyScored = false;
    }

    public SessionAssessmentStatistics finish(long durationNanos, boolean coverageAvailable,
                                                                     int directEarWarnings) {
        return totals.finish(durationNanos, coverageAvailable, directEarWarnings);
    }
}
