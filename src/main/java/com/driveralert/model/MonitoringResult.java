package com.driveralert.model;

import java.util.Objects;

/** Immutable detection state and statistics from one monitoring snapshot. */
public record MonitoringResult(
        DriverStatus status, EyeMetrics eyeMetrics, long eyeClosureMillis, int blinkCount,
        int warningCount, double framesPerSecond, MonitoringSettings settings) {
    public MonitoringResult {
        Objects.requireNonNull(status);
        Objects.requireNonNull(eyeMetrics);
        Objects.requireNonNull(settings);
    }

    public static MonitoringResult withoutObservation(
            DriverStatus status, long timestampNanos, double framesPerSecond, MonitoringSettings settings) {
        return new MonitoringResult(status, EyeMetrics.unavailable(timestampNanos), 0, 0, 0,
                framesPerSecond, settings);
    }

    public MonitoringResult trackingLost() {
        return new MonitoringResult(DriverStatus.TRACKING_LOST, EyeMetrics.unavailable(eyeMetrics.timestampNanos()),
                0, blinkCount, warningCount, framesPerSecond, settings);
    }
}
