package com.driveralert.model;

public record DistractionSettings(double horizontalThreshold, double verticalThreshold, long gazeMillis,
                                  long downMillis, long orientationMillis, long phoneMillis,
                                  int gazeWeight, int orientationWeight, int phoneWeight,
                                  double warningThreshold, long warningMillis, boolean audio) {
    public DistractionSettings {
        if (!threshold(horizontalThreshold) || !threshold(verticalThreshold)
                || !duration(gazeMillis) || !duration(downMillis) || !duration(orientationMillis)
                || !duration(phoneMillis) || !duration(warningMillis)
                || gazeWeight < 0 || orientationWeight < 0 || phoneWeight < 0
                || (long) gazeWeight + orientationWeight + phoneWeight != 100
                || !(warningThreshold > 0 && warningThreshold <= 100)) {
            throw new IllegalArgumentException("Use gaze thresholds above 0 and up to 0.5, durations 100–30,000 ms, "
                    + "nonnegative weights totaling 100, and a warning threshold above 0 and up to 100.");
        }
    }

    private static boolean threshold(double value) { return value > 0 && value <= .5; }
    private static boolean duration(long value) { return value >= 100 && value <= 30_000; }

    public static DistractionSettings defaults() {
        return new DistractionSettings(.14, .085, 1800, 1300, 2000, 1000, 45, 25, 30, 60, 1000, false);
    }
}
