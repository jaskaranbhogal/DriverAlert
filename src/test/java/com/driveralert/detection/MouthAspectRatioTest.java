package com.driveralert.detection;

import com.driveralert.model.Point2D;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class MouthAspectRatioTest {
    @Test
    void usesInnerMouthIndicesAndAllThreeDistances() {
        var landmarks = new Point2D[68];
        System.arraycopy(contour(1), 0, landmarks, 60, 8);
        assertEquals(.6, MouthAspectRatio.measure(landmarks), 1e-12);
        assertEquals(0, MouthAspectRatio.calculate(contour(0)));
    }

    @Test
    void isInvariantUnderUniformScalingAndTranslation() {
        var points = contour(1);
        for (int i = 0; i < points.length; i++) {
            var p = points[i];
            points[i] = new Point2D(p.x() * 7 + 100, p.y() * 7 - 22);
        }
        assertEquals(.6, MouthAspectRatio.calculate(points), 1e-12);
    }

    @Test
    void rejectsMissingDegenerateAndImplausibleGeometry() {
        assertTrue(Double.isNaN(MouthAspectRatio.measure(null)));
        assertTrue(Double.isNaN(MouthAspectRatio.measure(new Point2D[67])));
        for (Point2D invalid : new Point2D[] {null, new Point2D(Double.NaN, 0),
                new Point2D(0, Double.POSITIVE_INFINITY)}) {
            var mouth = contour(1);
            mouth[6] = invalid;
            assertTrue(Double.isNaN(MouthAspectRatio.calculate(mouth)));
        }
        var mouth = contour(1);
        mouth[4] = mouth[0];
        assertTrue(Double.isNaN(MouthAspectRatio.calculate(mouth)));
        assertTrue(Double.isNaN(MouthAspectRatio.calculate(contour(20))));
    }

    private static Point2D[] contour(double opening) {
        return new Point2D[] {new Point2D(0, 0), new Point2D(2, -2 * opening),
                new Point2D(5, -4 * opening), new Point2D(8, -3 * opening), new Point2D(10, 0),
                new Point2D(8, 3 * opening), new Point2D(5, 4 * opening), new Point2D(2, 2 * opening)};
    }
}
