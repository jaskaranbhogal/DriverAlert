package com.driveralert.model;

import java.util.concurrent.TimeUnit;

/** Experimental MAR and rolling analytics configuration. */
public record FatigueSettings(double mouthOpenThreshold, double mouthCloseThreshold, long minimumYawnMillis,
                              long windowMillis, long minimumValidMillis, double minimumCoverage, double wideMouthThreshold) {
    public FatigueSettings(double mouthOpenThreshold, double mouthCloseThreshold, long minimumYawnMillis,
                           long windowMillis, long minimumValidMillis, double minimumCoverage) {
        this(mouthOpenThreshold, mouthCloseThreshold, minimumYawnMillis, windowMillis, minimumValidMillis,
                minimumCoverage, 0);
    }
    public static final double MAXIMUM_MAR = 2.0;
    private static final long MAX_MILLIS = TimeUnit.NANOSECONDS.toMillis(Long.MAX_VALUE);

    public FatigueSettings {
        if (!Double.isFinite(mouthOpenThreshold) || !Double.isFinite(mouthCloseThreshold)
                || mouthCloseThreshold <= 0 || mouthOpenThreshold <= mouthCloseThreshold || mouthOpenThreshold > MAXIMUM_MAR) {
            throw new IllegalArgumentException("MAR thresholds must be finite with 0 < close < open ≤ 2.");
        }
        if (wideMouthThreshold == 0) {
            wideMouthThreshold = Math.min(MAXIMUM_MAR, mouthOpenThreshold + .25 * (mouthOpenThreshold - mouthCloseThreshold));
        }
        if (!Double.isFinite(wideMouthThreshold) || wideMouthThreshold < mouthOpenThreshold
                || wideMouthThreshold > MAXIMUM_MAR) {
            throw new IllegalArgumentException("Wide-mouth threshold must be at least the opening threshold and at most 2.");
        }
        if (minimumYawnMillis <= 0 || minimumYawnMillis > MAX_MILLIS) {
            throw new IllegalArgumentException("Yawn duration must be positive and convertible to nanoseconds.");
        }
        if (windowMillis <= 0 || windowMillis > 300_000 || minimumValidMillis <= 0 || minimumValidMillis > windowMillis
                || !Double.isFinite(minimumCoverage) || minimumCoverage <= 0 || minimumCoverage > 1) {
            throw new IllegalArgumentException("Use a window up to 300 seconds, valid time within the window, and coverage above 0% up to 100%.");
        }
    }

    public FatigueSettings withMouthThresholds(double close, double open, double wide) {
        return new FatigueSettings(open, close, minimumYawnMillis, windowMillis, minimumValidMillis, minimumCoverage, wide);
    }

    public static FatigueSettings defaults() {
        return new FatigueSettings(0.45, 0.35, 1_500, 60_000, 10_000, 0.70);
    }
}
