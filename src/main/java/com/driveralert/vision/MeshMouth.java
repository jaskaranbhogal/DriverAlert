package com.driveralert.vision;

import com.driveralert.vision.LandmarkDetector.Landmark;
import java.util.Arrays;
import java.util.List;

/** Inner-lip rails from the 478-point Face Mesh V2 topology. */
public final class MeshMouth {
    private static final int[] UPPER = {78, 191, 80, 81, 82, 13, 312, 311, 310, 415, 308};
    private static final int[] LOWER = {78, 95, 88, 178, 87, 14, 317, 402, 318, 324, 308};

    public record Reading(double opening, double geometry) {
        public static final Reading UNAVAILABLE = new Reading(Double.NaN, Double.NaN);
    }

    private MeshMouth() {}

    static int[] contour(boolean upper) {
        return upper ? UPPER : LOWER;
    }

    public static Reading measure(List<Landmark> points) {
        if (points.size() != 478) return Reading.UNAVAILABLE;
        var left = points.get(UPPER[0]);
        var right = points.get(UPPER[10]);
        var chin = points.get(152);
        var forehead = points.get(10);
        if (!finite(left) || !finite(right) || !finite(chin) || !finite(forehead)) return Reading.UNAVAILABLE;
        double dx = right.x() - left.x();
        double dy = right.y() - left.y();
        double width = Math.hypot(dx, dy);
        double faceHeight = Math.hypot(chin.x() - forehead.x(), chin.y() - forehead.y());
        if (width < 8 || width < .16 * faceHeight || width > .80 * faceHeight) return Reading.UNAVAILABLE;
        double ux = dx / width;
        double uy = dy / width;
        double down = (chin.y() - forehead.y()) * ux - (chin.x() - forehead.x()) * uy;
        if (down < .55 * faceHeight) return Reading.UNAVAILABLE;

        double[] heights = new double[5];
        int count = 0;
        double previousPosition = -.15;
        for (int i = 3; i <= 7; i++) {
            var top = points.get(UPPER[i]);
            var bottom = points.get(LOWER[i]);
            if (!finite(top) || !finite(bottom)) {
                if (i == 5) return Reading.UNAVAILABLE;
                continue;
            }
            double opening = (ux * (bottom.y() - top.y()) - uy * (bottom.x() - top.x())) / width;
            double shear = (ux * (bottom.x() - top.x()) + uy * (bottom.y() - top.y())) / width;
            double position = (ux * ((top.x() + bottom.x()) * .5 - left.x())
                    + uy * ((top.y() + bottom.y()) * .5 - left.y())) / width;
            if (position <= previousPosition || position > 1.15 || Math.abs(shear) > .23
                    || opening < -.04 || opening > 1.5) return Reading.UNAVAILABLE;
            previousPosition = position;
            heights[count++] = Math.max(0, opening);
        }
        if (count < 3) return Reading.UNAVAILABLE;
        Arrays.sort(heights, 0, count);
        double median = (heights[(count - 1) / 2] + heights[count / 2]) / 2;
        if (heights[count - 1] - heights[0] > Math.max(.15, .60 * median)) return Reading.UNAVAILABLE;
        return new Reading(median, count / 5.0);
    }

    private static boolean finite(Landmark point) {
        return point != null && Float.isFinite(point.x()) && Float.isFinite(point.y());
    }
}
