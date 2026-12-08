package com.driveralert.detection;

/** Time-aware exponential filter with a faster response to large changes. */
public final class TimedSmoother {
    private final long expiry;
    private final double timeConstant;
    private final double responseScale;
    private double filtered = Double.NaN;
    private long previous;

    public TimedSmoother(long expiryMillis, double timeConstantMillis, double responseScale) {
        expiry = expiryMillis * 1_000_000;
        timeConstant = timeConstantMillis * 1_000_000;
        this.responseScale = responseScale;
    }

    public double observe(double value, long time) {
        if (!Double.isFinite(value)) {
            reset();
            return Double.NaN;
        }
        long gap = time - previous;
        if (!Double.isFinite(filtered) || gap <= 0 || gap > expiry) {
            filtered = value;
        } else {
            double delta = value - filtered;
            double acceleration = 1 + Math.abs(delta) / responseScale;
            filtered += -Math.expm1(-gap * acceleration / timeConstant) * delta;
        }
        previous = time;
        return filtered;
    }

    public void reset() {
        filtered = Double.NaN;
    }
}
