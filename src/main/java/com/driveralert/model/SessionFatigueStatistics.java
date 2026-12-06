package com.driveralert.model;

import java.util.OptionalLong;

public record SessionFatigueStatistics(int potentialYawns, OptionalLong longestMouthOpeningMillis,
                                       EyeEventStatistics eyeEvents, double sessionEyeClosurePercent,
                                       double eyeCoverage, double mouthCoverage) {
    public static SessionFatigueStatistics empty() {
        return new SessionFatigueStatistics(0, OptionalLong.empty(), EyeEventStatistics.empty(),
                Double.NaN, Double.NaN, Double.NaN);
    }
}
