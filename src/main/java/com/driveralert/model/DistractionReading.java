package com.driveralert.model;

public record DistractionReading(State state, GazeReading gaze, PhoneState phone, Double phoneConfidence,
                                 Double score, double gazePoints, double orientationPoints, double phonePoints,
                                 double availableWeight, long gazeMillis, long orientationMillis, long phoneMillis,
                                 double gazeCoverage, double objectCoverage, int gazeEvents, int downEvents,
                                 int orientationEvents, int phoneEvents, int relatedEvents, int warnings,
                                 boolean warningActive, long timestamp, long segment) {
    public enum State { MONITORING, BRIEF_DEVIATION, SUSTAINED_DEVIATION, EXPERIMENTAL_WARNING,
        INSUFFICIENT_EVIDENCE, TRACKING_UNAVAILABLE }
    public enum PhoneState { UNAVAILABLE, ABSENT, VISIBLE, SUSTAINED, POSSIBLY_RELATED }

    public static DistractionReading empty(long timestamp) {
        return new DistractionReading(State.TRACKING_UNAVAILABLE,
                GazeReading.unavailable(GazeReading.Calibration.defaults()), PhoneState.UNAVAILABLE,
                null, null, 0, 0, 0, 0, 0, 0, 0, Double.NaN, Double.NaN, 0, 0, 0, 0, 0, 0,
                false, timestamp, 0);
    }

    public DistractionReading stale() {
        return new DistractionReading(State.TRACKING_UNAVAILABLE, GazeReading.unavailable(gaze.calibration()),
                PhoneState.UNAVAILABLE, null, null, 0, 0, 0, 0, 0, 0, 0, gazeCoverage, objectCoverage, gazeEvents,
                downEvents, orientationEvents, phoneEvents, relatedEvents, warnings, false, timestamp, segment);
    }
}
