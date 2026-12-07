package com.driveralert.model;

public record GazeReading(Direction direction, double x, double y, double quality, boolean compensated,
                          Calibration calibration) {
    public enum Direction { UNAVAILABLE, FORWARD, LEFT, RIGHT, UP, DOWN }
    public enum CalibrationState { DEFAULT, COLLECTING, CALIBRATED, FAILED, CANCELED }
    public record Calibration(CalibrationState state, Double neutralX, Double neutralY, double progress) {
        public static Calibration defaults() { return new Calibration(CalibrationState.DEFAULT, null, null, 0); }
    }

    public static GazeReading unavailable(Calibration calibration) {
        return new GazeReading(Direction.UNAVAILABLE, Double.NaN, Double.NaN, Double.NaN, false, calibration);
    }
}
