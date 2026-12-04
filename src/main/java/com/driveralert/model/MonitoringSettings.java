package com.driveralert.model;

import java.util.concurrent.TimeUnit;

/** EAR thresholds and millisecond durations for one monitoring session. */
public record MonitoringSettings(
        double closureThreshold, double reopeningThreshold, long minimumBlinkMillis,
        long maximumBlinkMillis, long cautionMillis, long warningMillis, long maximumObservationGapMillis) {
    private static final long MAX_MILLIS = TimeUnit.NANOSECONDS.toMillis(Long.MAX_VALUE);

    public MonitoringSettings {
        if (!Double.isFinite(closureThreshold) || closureThreshold <= 0
                || !Double.isFinite(reopeningThreshold) || reopeningThreshold <= closureThreshold) {
            throw new IllegalArgumentException("EAR thresholds must be finite, positive and strictly ordered.");
        }
        if (minimumBlinkMillis <= 0 || maximumBlinkMillis < minimumBlinkMillis
                || cautionMillis <= maximumBlinkMillis || warningMillis <= cautionMillis
                || warningMillis > MAX_MILLIS) {
            throw new IllegalArgumentException("Expected positive durations with min blink ≤ max blink < caution < warning.");
        }
        if (maximumObservationGapMillis <= 0 || maximumObservationGapMillis > MAX_MILLIS) {
            throw new IllegalArgumentException("Observation gap must be positive and convertible to nanoseconds.");
        }
    }

    public static MonitoringSettings defaults() {
        return new MonitoringSettings(0.20, 0.23, 60, 500, 1_000, 2_000, 250);
    }
}
