package com.driveralert.model;

import java.util.OptionalLong;

public record MouthMetrics(Status status, double mar, long openingMillis, int potentialYawns,
                           OptionalLong lastCompletedOpeningMillis, OptionalLong longestOpeningMillis) {
    public enum Status { UNAVAILABLE, NORMAL, MOUTH_OPEN, POSSIBLE_YAWN, SUSTAINED_WIDE_OPENING }

    public static MouthMetrics empty() {
        return new MouthMetrics(Status.UNAVAILABLE, Double.NaN, 0, 0, OptionalLong.empty(), OptionalLong.empty());
    }

    public MouthMetrics withoutObservation() {
        return new MouthMetrics(Status.UNAVAILABLE, Double.NaN, 0, potentialYawns,
                lastCompletedOpeningMillis, longestOpeningMillis);
    }
}
