package com.driveralert.model;

public record HeadPoseSettings(boolean showAxes, double turnDegrees, double pitchDegrees, double tiltDegrees,
                               long sustainedMillis, double nodDegrees, double nodRecoveryDegrees,
                               long nodMinimumMillis, long nodMaximumMillis, long smoothingMillis,
                               double maximumReprojectionError) {
    public HeadPoseSettings {
        if (!angle(turnDegrees) || !angle(pitchDegrees) || !angle(tiltDegrees)
                || !angle(nodDegrees) || !angle(nodRecoveryDegrees) || nodRecoveryDegrees >= nodDegrees) {
            throw new IllegalArgumentException("Use angles above 0° and up to 75°, with nod recovery below excursion.");
        }
        if (sustainedMillis < 1 || sustainedMillis > 60_000 || nodMinimumMillis < 1
                || nodMaximumMillis <= nodMinimumMillis || nodMaximumMillis > 10_000
                || smoothingMillis < 0 || smoothingMillis > 1_000) {
            throw new IllegalArgumentException("Use 1–60,000 ms for sustained orientation, ordered nod times up to 10,000 ms, and 0–1,000 ms smoothing.");
        }
        if (!Double.isFinite(maximumReprojectionError) || maximumReprojectionError <= 0
                || maximumReprojectionError > .25) {
            throw new IllegalArgumentException("Use a reprojection limit above 0% and up to 25% of eye span.");
        }
    }

    private static boolean angle(double degrees) {
        return Double.isFinite(degrees) && degrees > 0 && degrees <= 75;
    }

    public HeadPoseSettings withAxes(boolean enabled) {
        return new HeadPoseSettings(enabled, turnDegrees, pitchDegrees, tiltDegrees, sustainedMillis, nodDegrees,
                nodRecoveryDegrees, nodMinimumMillis, nodMaximumMillis, smoothingMillis, maximumReprojectionError);
    }

    public static HeadPoseSettings defaults() {
        return new HeadPoseSettings(false, 25, 20, 25, 2_000, 15, 8, 100, 2_500, 80, .08);
    }
}
