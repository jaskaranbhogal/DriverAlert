package com.driveralert.analytics;

/** Null values indicate unavailable observations. Segment IDs prevent charts from bridging breaks. */
public record SessionSample(long timeMillis, Double fatigueScore, Double ear, Double mar, Double closurePercent,
                            Double pitchDegrees, Double yawDegrees, Double rollDegrees, boolean tracking,
                            long eyeSegment, long mouthSegment, long poseSegment, long assessmentSegment) {
    public SessionSample {
        if (timeMillis < 0 || eyeSegment < 0 || mouthSegment < 0 || poseSegment < 0 || assessmentSegment < 0
                || !within(fatigueScore, 0, 100) || !within(closurePercent, 0, 100)
                || !within(ear, 0, Double.MAX_VALUE) || !within(mar, 0, Double.MAX_VALUE)
                || !within(pitchDegrees, -180, 180) || !within(yawDegrees, -180, 180)
                || !within(rollDegrees, -180, 180)) {
            throw new IllegalArgumentException("Invalid analytical sample.");
        }
    }

    private static boolean within(Double value, double min, double max) {
        return value == null || value >= min && value <= max;
    }
}
