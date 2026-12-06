package com.driveralert.model;

import java.util.Optional;
import java.util.OptionalLong;

public record SessionPoseStatistics(int potentialNods, int sustainedEvents, int leftTurns, int rightTurns,
                                    OptionalLong longestSustainedMillis, Optional<PoseAngles> maximumAbsoluteAngles,
                                    OptionalLong validPoseMillis, double coverage, OptionalLong nonNeutralMillis,
                                    double nonNeutralPercent, PoseCalibrationResult calibration) {
    public static SessionPoseStatistics empty() {
        return new SessionPoseStatistics(0, 0, 0, 0, OptionalLong.empty(), Optional.empty(),
                OptionalLong.empty(), Double.NaN, OptionalLong.empty(), Double.NaN, PoseCalibrationResult.idle());
    }

    public int sustainedHeadTurns() {
        return leftTurns + rightTurns;
    }
}
