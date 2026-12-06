package com.driveralert.model;

import java.util.Optional;

public record HeadPoseMetrics(HeadPoseSettings settings, Optional<HeadPoseEstimate> estimate,
                              Optional<PoseAngles> relative, OrientationStatus orientation,
                              boolean sustained, long currentOrientationMillis, int potentialNods,
                              int sustainedEvents, Optional<Nod> lastNod, long segment,
                              PoseCalibrationResult calibration, int sustainedHeadTurns, double nonNeutralPercent) {
    public record Nod(long durationMillis, double peakPitchDegrees) {}

    public HeadPoseMetrics(HeadPoseSettings settings, Optional<HeadPoseEstimate> estimate,
                           Optional<PoseAngles> relative, OrientationStatus orientation, boolean sustained,
                           long currentOrientationMillis, int potentialNods, int sustainedEvents,
                           Optional<Nod> lastNod, long segment, PoseCalibrationResult calibration) {
        this(settings, estimate, relative, orientation, sustained, currentOrientationMillis, potentialNods,
                sustainedEvents, lastNod, segment, calibration, 0, Double.NaN);
    }

    public static HeadPoseMetrics empty(HeadPoseSettings settings) {
        return new HeadPoseMetrics(settings, Optional.empty(), Optional.empty(), OrientationStatus.UNAVAILABLE,
                false, 0, 0, 0, Optional.empty(), 0, PoseCalibrationResult.idle());
    }

    public HeadPoseMetrics withoutObservation(HeadPoseSettings next, PoseCalibrationResult progress) {
        return new HeadPoseMetrics(next, Optional.empty(), Optional.empty(), OrientationStatus.UNAVAILABLE, false,
                0, potentialNods, sustainedEvents, lastNod, segment, progress, sustainedHeadTurns, nonNeutralPercent);
    }
}
