package com.driveralert.model;

/** A pair of dimensionless EAR measurements from one monotonic observation. */
public record EyeMetrics(double leftEAR, double rightEAR, boolean trackingValid, long timestampNanos) {
    public EyeMetrics {
        trackingValid = trackingValid && usable(leftEAR) && usable(rightEAR);
        if (!trackingValid) {
            leftEAR = Double.NaN;
            rightEAR = Double.NaN;
        }
    }

    public static EyeMetrics unavailable(long timestampNanos) {
        return new EyeMetrics(Double.NaN, Double.NaN, false, timestampNanos);
    }

    public double averageEAR() {
        return leftEAR / 2.0 + rightEAR / 2.0;
    }

    private static boolean usable(double ratio) {
        return Double.isFinite(ratio) && ratio >= 0;
    }
}
