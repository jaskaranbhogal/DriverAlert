package com.driveralert.detection;

import com.driveralert.model.EyeMetrics;
import com.driveralert.model.Point2D;

public final class EyeAspectRatio {
    private static final double MINIMUM_WIDTH = 1e-6;

    private EyeAspectRatio() {}

    /** Uses six contour points starting at one eye corner. Invalid input returns NaN. */
    public static double calculate(Point2D[] eye) {
        if (eye == null || eye.length != 6) {
            return Double.NaN;
        }
        for (Point2D point : eye) {
            if (point == null || !Double.isFinite(point.x()) || !Double.isFinite(point.y())) {
                return Double.NaN;
            }
        }

        double width = eye[0].distanceTo(eye[3]);
        if (!Double.isFinite(width) || width < MINIMUM_WIDTH) {
            return Double.NaN;
        }
        double upperPair = eye[1].distanceTo(eye[5]);
        double lowerPair = eye[2].distanceTo(eye[4]);
        double ratio = (upperPair / 2) / width + (lowerPair / 2) / width;
        return Double.isFinite(ratio) ? ratio : Double.NaN;
    }

    public static EyeMetrics measure(Point2D[] leftEye, Point2D[] rightEye, long timestampNanos) {
        return new EyeMetrics(calculate(leftEye), calculate(rightEye), true, timestampNanos);
    }
}
