package com.driveralert.detection;

import com.driveralert.model.FatigueSettings;
import com.driveralert.model.Point2D;
import java.util.Arrays;

public final class MouthAspectRatio {
    public static final int FIRST_INDEX = 60;
    public static final int POINT_COUNT = 8;

    private MouthAspectRatio() {}

    /** Uses the eight inner-mouth points in LBF order. NaN represents unavailable geometry. */
    public static double calculate(Point2D[] mouth) {
        if (mouth == null || mouth.length != POINT_COUNT) {
            return Double.NaN;
        }
        for (var point : mouth) {
            if (point == null || !Double.isFinite(point.x()) || !Double.isFinite(point.y())) {
                return Double.NaN;
            }
        }
        double width = mouth[0].distanceTo(mouth[4]);
        if (!Double.isFinite(width) || width < 1e-6) {
            return Double.NaN;
        }
        double ratio = (mouth[1].distanceTo(mouth[7]) / width
                + mouth[2].distanceTo(mouth[6]) / width + mouth[3].distanceTo(mouth[5]) / width) / 3;
        return Double.isFinite(ratio) && ratio <= FatigueSettings.MAXIMUM_MAR ? ratio : Double.NaN;
    }

    public static double measure(Point2D[] landmarks) {
        if (landmarks == null || landmarks.length != 68) {
            return Double.NaN;
        }
        return calculate(Arrays.copyOfRange(landmarks, FIRST_INDEX, FIRST_INDEX + POINT_COUNT));
    }
}
