package com.driveralert.model;

public record FatigueMetrics(FatigueSettings settings, MouthMetrics mouth, EyeEventStatistics eyeEvents,
                             double rollingClosurePercent, double blinksPerMinute, double yawnsPerMinute,
                             double eyeCoverage, double mouthCoverage, long eyeSegment, long mouthSegment) {
    public static FatigueMetrics empty() {
        return empty(FatigueSettings.defaults());
    }

    public static FatigueMetrics empty(FatigueSettings settings) {
        return new FatigueMetrics(settings, MouthMetrics.empty(), EyeEventStatistics.empty(),
                Double.NaN, Double.NaN, Double.NaN, Double.NaN, Double.NaN, 0, 0);
    }

    public FatigueMetrics withoutObservation(FatigueSettings activeSettings) {
        return new FatigueMetrics(activeSettings, mouth.withoutObservation(), eyeEvents,
                Double.NaN, Double.NaN, Double.NaN, Double.NaN, Double.NaN, eyeSegment, mouthSegment);
    }
}
