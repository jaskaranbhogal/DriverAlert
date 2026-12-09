package com.driveralert.service;

import com.driveralert.detection.HeadNodDetector;
import com.driveralert.detection.HeadOrientationDetector;
import com.driveralert.detection.HeadPoseCalibration;
import com.driveralert.detection.PoseSmoother;
import com.driveralert.model.HeadPoseEstimate;
import com.driveralert.model.HeadPoseMetrics;
import com.driveralert.model.HeadPoseSettings;
import com.driveralert.model.PoseAngles;
import com.driveralert.model.PoseCalibrationResult;
import com.driveralert.model.PoseCalibrationResult.State;
import com.driveralert.model.SessionPoseStatistics;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.concurrent.TimeUnit;

/** Worker-owned pose configuration, observation continuity and session aggregates. */
final class PoseAnalysis {
    enum Action { APPLY, CALIBRATE, CANCEL, RESET }
    record Control(HeadPoseSettings settings, Action action) {}

    private final PoseSmoother smoother = new PoseSmoother();
    private final HeadOrientationDetector orientation = new HeadOrientationDetector();
    private final HeadNodDetector nod = new HeadNodDetector();
    private Control applied;
    private HeadPoseSettings settings;
    private HeadPoseCalibration collector;
    private PoseCalibrationResult calibration = PoseCalibrationResult.idle();
    private long segment;
    private boolean seen;
    private boolean previousValid;
    private long previousTime;
    private long previousMaxGap;
    private long validPose;
    private long classified;
    private long nonNeutral;
    private PoseAngles peak;

    void useNeutral(PoseAngles neutral) {
        var next = Optional.ofNullable(neutral);
        if (!calibration.neutral().equals(next)) {
            calibration = neutral == null ? PoseCalibrationResult.idle()
                    : new PoseCalibrationResult(State.SUCCEEDED, 1, 0, next);
            breakObservation();
        }
    }

    HeadPoseMetrics observe(Control control, HeadPoseEstimate measurement, boolean reliable,
                            long timestamp, long received, long maxGap) {
        if (applied != control) {
            apply(control, received);
        }
        long interval = timestamp - previousTime;
        boolean ordered = !seen || interval > 0;
        boolean usable = reliable && ordered && measurement != null && measurement.angles().finite()
                && Double.isFinite(measurement.normalizedError()) && measurement.normalizedError() >= 0
                && measurement.normalizedError() <= settings.maximumReprojectionError();
        if (!usable || seen && (interval > maxGap || maxGap != previousMaxGap)) {
            breakObservation();
        }
        if (usable && previousValid) {
            validPose += interval;
        }
        previousValid = usable;
        if (ordered) {
            previousTime = timestamp;
        }
        seen = true;
        previousMaxGap = maxGap;

        PoseAngles angles = usable ? measurement.angles() : null;
        boolean calibrating = collector != null;
        if (calibrating) {
            calibration = collector.observe(angles, received, maxGap);
            if (calibration.state() != State.COLLECTING) {
                collector = null;
                breakObservation();
            }
        }

        PoseAngles smoothed = smoother.observe(calibrating ? null : angles, timestamp, settings.smoothingMillis(), maxGap);
        PoseAngles relative = smoothed == null ? null
                : calibration.neutral().map(smoothed::inNeutralFrame).orElse(smoothed);
        var reading = orientation.observe(relative, timestamp, maxGap, settings);
        if (relative != null) {
            recordPeak(relative);
        }
        boolean neutralAxes = relative != null && Math.abs(relative.yaw()) < settings.turnDegrees() * .75
                && Math.abs(relative.roll()) < settings.tiltDegrees() * .75;
        nod.observe(relative == null ? Double.NaN : relative.pitch(), neutralAxes, timestamp, maxGap, settings);
        classified += reading.validNanos();
        nonNeutral += reading.nonNeutralNanos();
        return new HeadPoseMetrics(settings, Optional.ofNullable(usable ? measurement : null),
                Optional.ofNullable(relative), reading.status(), reading.sustained(), reading.durationMillis(),
                nod.count(), orientation.events(), nod.last(), segment, calibration,
                orientation.leftTurns() + orientation.rightTurns(), nonNeutralPercent());
    }

    private void apply(Control next, long now) {
        applied = next;
        boolean metricsChanged = settings == null || !settings.withAxes(next.settings().showAxes()).equals(next.settings());
        settings = next.settings();
        if (metricsChanged || next.action() != Action.APPLY) {
            breakObservation();
        }
        switch (next.action()) {
            case CALIBRATE -> {
                collector = new HeadPoseCalibration(now, calibration.neutral());
                calibration = PoseCalibrationResult.collecting(calibration.neutral());
            }
            case CANCEL -> {
                calibration = collector == null
                        ? new PoseCalibrationResult(State.CANCELED, 0, 0, calibration.neutral()) : collector.cancel();
                collector = null;
            }
            case RESET -> {
                collector = null;
                calibration = PoseCalibrationResult.idle();
            }
            case APPLY -> {
                if (metricsChanged && collector != null) {
                    calibration = collector.cancel();
                    collector = null;
                }
            }
        }
    }

    private void breakObservation() {
        smoother.reset();
        orientation.breakObservation();
        nod.breakObservation();
        previousValid = false;
        segment++;
    }

    private void recordPeak(PoseAngles angles) {
        if (peak == null) {
            peak = PoseAngles.ZERO;
        }
        peak = new PoseAngles(Math.max(peak.pitch(), Math.abs(angles.pitch())),
                Math.max(peak.yaw(), Math.abs(angles.yaw())), Math.max(peak.roll(), Math.abs(angles.roll())));
    }

    SessionPoseStatistics finish(long span, boolean coverageAvailable) {
        var progress = collector == null ? calibration : collector.cancel();
        return new SessionPoseStatistics(nod.count(), orientation.events(), orientation.leftTurns(),
                orientation.rightTurns(), orientation.longestSustainedMillis(), Optional.ofNullable(peak),
                validPose > 0 ? duration(validPose) : OptionalLong.empty(),
                coverageAvailable ? Math.min(validPose, span) / (double) span : Double.NaN,
                classified > 0 ? duration(nonNeutral) : OptionalLong.empty(),
                nonNeutralPercent(), progress);
    }

    private double nonNeutralPercent() {
        return classified > 0 ? nonNeutral * 100.0 / classified : Double.NaN;
    }

    private static OptionalLong duration(long nanos) {
        return OptionalLong.of(TimeUnit.NANOSECONDS.toMillis(nanos));
    }
}
