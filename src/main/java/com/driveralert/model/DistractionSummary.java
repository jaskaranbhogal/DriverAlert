package com.driveralert.model;

public record DistractionSummary(String provider, String modelVersion, String phoneModelVersion, GazeReading.Calibration gazeCalibration,
                                  Double gazeCoverage, Double objectCoverage, Double fullCoverage,
                                  Double averageScore, Double maximumScore, int gazeEvents, int downEvents,
                                  int orientationEvents, int phoneObservations, int phoneEvents,
                                  int relatedEvents, int warnings, Double meanFaceMillis,
                                  Double meanObjectMillis, DistractionSettings settings) {
    public DistractionSummary {
        java.util.Objects.requireNonNull(modelVersion);
        java.util.Objects.requireNonNull(gazeCalibration);
        java.util.Objects.requireNonNull(settings);
        if (!bounded(gazeCoverage, 1) || !bounded(objectCoverage, 1) || !bounded(fullCoverage, 1)
                || !bounded(averageScore, 100) || !bounded(maximumScore, 100)
                || !bounded(meanFaceMillis, Double.MAX_VALUE) || !bounded(meanObjectMillis, Double.MAX_VALUE)
                || gazeEvents < 0 || downEvents < 0 || orientationEvents < 0 || phoneObservations < 0
                || phoneEvents < 0 || relatedEvents < 0 || warnings < 0) {
            throw new IllegalArgumentException("Invalid session distraction statistics.");
        }
    }

    private static boolean bounded(Double value, double maximum) {
        return value == null || value >= 0 && value <= maximum;
    }
}
