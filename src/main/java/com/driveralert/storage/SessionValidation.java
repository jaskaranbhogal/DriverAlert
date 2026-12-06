package com.driveralert.storage;

import com.driveralert.analytics.SessionRecord;
import com.driveralert.model.PoseCalibrationResult;
import java.util.OptionalLong;

final class SessionValidation {
    private SessionValidation() {}

    static void check(SessionRecord record) {
        var summary = record.summary();
        require(summary.blinks() >= 0 && summary.cautions() >= 0 && summary.warnings() >= 0);
        metric(summary.averageFps(), Double.MAX_VALUE);
        metric(summary.trackingCoverage(), 1);
        duration(summary.longestClosureMillis(), summary.validTrackingMillis(), summary.unavailableTrackingMillis());

        var fatigue = summary.fatigue();
        var eyes = fatigue.eyeEvents();
        require(fatigue.potentialYawns() >= 0 && eyes.extendedClosures() >= 0);
        duration(fatigue.longestMouthOpeningMillis(), eyes.averageBlinkMillis(), eyes.longestBlinkMillis(),
                eyes.averageCompletedClosureMillis(), eyes.longestObservedClosureMillis(), eyes.lastCompletedBlinkMillis(),
                eyes.lastCompletedClosureMillis());
        metric(fatigue.sessionEyeClosurePercent(), 100);
        metric(fatigue.eyeCoverage(), 1);
        metric(fatigue.mouthCoverage(), 1);

        var pose = summary.pose();
        require(pose.potentialNods() >= 0 && pose.sustainedEvents() >= 0 && pose.leftTurns() >= 0
                && pose.rightTurns() >= 0 && (long) pose.leftTurns() + pose.rightTurns() <= pose.sustainedEvents());
        duration(pose.longestSustainedMillis(), pose.validPoseMillis(), pose.nonNeutralMillis());
        metric(pose.coverage(), 1);
        metric(pose.nonNeutralPercent(), 100);
        var calibration = pose.calibration();
        require(calibration.state() != null && calibration.samples() >= 0
                && calibration.fraction() >= 0 && calibration.fraction() <= 1
                && (calibration.state() != PoseCalibrationResult.State.SUCCEEDED || calibration.neutral().isPresent()));

        var assessment = summary.assessment();
        require(assessment.insufficientMillis() >= 0 && assessment.combinedNotifications() >= 0
                && assessment.directEarWarnings() == summary.warnings());
        assessment.averageScore().ifPresent(value -> metric(value, 100));
        assessment.maximumScore().ifPresent(value -> metric(value, 100));
        require(assessment.levelMillis().values().stream().allMatch(value -> value >= 0));
        require(assessment.settings().equals(record.finalConfiguration().assessment()));
        require(summary.profile().equals(record.finalConfiguration().eyes()));
        require(java.util.Objects.equals(calibration.neutral().orElse(null), record.finalConfiguration().neutralPose()));
        pose.maximumAbsoluteAngles().ifPresent(angles ->
                require(angles.finite() && angles.pitch() >= 0 && angles.yaw() >= 0 && angles.roll() >= 0));
    }

    private static void metric(double value, double bound) {
        require(Double.isNaN(value) || value >= 0 && value <= bound);
    }

    private static void duration(OptionalLong... values) {
        for (OptionalLong value : values) {
            require(value.orElse(0) >= 0);
        }
    }

    private static void require(boolean valid) {
        if (!valid) {
            throw new IllegalArgumentException("Session statistics failed validation.");
        }
    }
}
