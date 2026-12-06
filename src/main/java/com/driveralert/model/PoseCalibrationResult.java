package com.driveralert.model;

import java.util.Optional;

public record PoseCalibrationResult(State state, double fraction, int samples, Optional<PoseAngles> neutral) {
    public enum State { IDLE, COLLECTING, SUCCEEDED, FAILED, CANCELED }

    public static PoseCalibrationResult idle() {
        return new PoseCalibrationResult(State.IDLE, 0, 0, Optional.empty());
    }

    public static PoseCalibrationResult collecting(Optional<PoseAngles> neutral) {
        return new PoseCalibrationResult(State.COLLECTING, 0, 0, neutral);
    }
}
