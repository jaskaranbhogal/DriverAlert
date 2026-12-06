package com.driveralert.model;

import java.util.OptionalLong;

public record EyeEventStatistics(OptionalLong averageBlinkMillis, OptionalLong longestBlinkMillis,
                                 int extendedClosures, OptionalLong averageCompletedClosureMillis,
                                 OptionalLong longestObservedClosureMillis) {
    public static EyeEventStatistics empty() {
        var empty = OptionalLong.empty();
        return new EyeEventStatistics(empty, empty, 0, empty, empty);
    }
}
