package com.driveralert.detection;

import com.driveralert.model.Point2D;
import java.util.Arrays;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EyeAspectRatioTest {
    private static final double EPSILON = 1e-12;

    @Test
    void computesOpenAndClosedRatios() {
        assertEquals(0.4, EyeAspectRatio.calculate(eye(4)), EPSILON);
        assertEquals(0.0, EyeAspectRatio.calculate(eye(0)), EPSILON);
    }

    @Test
    void includesBothVerticalDistances() {
        Point2D[] eye = eye(4);
        eye[4] = new Point2D(7, 0);
        assertEquals(0.3, EyeAspectRatio.calculate(eye), EPSILON);
    }

    @Test
    void isInvariantToScaleAndTranslation() {
        assertEquals(0.4, EyeAspectRatio.calculate(transform(eye(4), 3, 0, 0)), EPSILON);
        assertEquals(0.4, EyeAspectRatio.calculate(transform(eye(4), 1, -19, 5)), EPSILON);
    }

    @Test
    void rejectsNullAndWrongSizeInput() {
        assertTrue(Double.isNaN(EyeAspectRatio.calculate(null)));
        assertTrue(Double.isNaN(EyeAspectRatio.calculate(Arrays.copyOf(eye(4), 5))));
        assertTrue(Double.isNaN(EyeAspectRatio.calculate(Arrays.copyOf(eye(4), 7))));
        Point2D[] points = eye(4);
        points[3] = null;
        assertTrue(Double.isNaN(EyeAspectRatio.calculate(points)));
    }

    @ParameterizedTest
    @ValueSource(doubles = {Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY})
    void rejectsNonFinitePointCoordinates(double invalid) {
        Point2D[] points = eye(4);
        points[2] = new Point2D(7, invalid);
        assertTrue(Double.isNaN(EyeAspectRatio.calculate(points)));
    }

    @ParameterizedTest
    @ValueSource(doubles = {0, 1e-8})
    void rejectsZeroAndNearZeroWidths(double width) {
        Point2D[] points = eye(4);
        points[3] = new Point2D(width, 0);
        assertTrue(Double.isNaN(EyeAspectRatio.calculate(points)));
    }

    @Test
    void rejectsOverflowingDistances() {
        Point2D[] points = eye(4);
        points[1] = new Point2D(3, Double.MAX_VALUE);
        points[5] = new Point2D(3, -Double.MAX_VALUE);
        assertTrue(Double.isNaN(EyeAspectRatio.calculate(points)));
    }

    @Test
    void calculatesPerEyeMeasurementsAndTheirAverage() {
        var metrics = EyeAspectRatio.measure(eye(4), eye(2), -10);
        assertTrue(metrics.trackingValid());
        assertEquals(0.4, metrics.leftEAR(), EPSILON);
        assertEquals(0.2, metrics.rightEAR(), EPSILON);
        assertEquals(0.3, metrics.averageEAR(), EPSILON);
        assertEquals(-10, metrics.timestampNanos());
    }

    @Test
    void requiresTwoValidEyes() {
        var metrics = EyeAspectRatio.measure(eye(4), null, 100);
        assertFalse(metrics.trackingValid());
        assertEquals(.4, metrics.leftEAR(), EPSILON);
        assertTrue(Double.isNaN(metrics.rightEAR()));
        assertTrue(Double.isNaN(metrics.averageEAR()));
    }

    private static Point2D[] eye(double opening) {
        double half = opening / 2;
        return new Point2D[] {new Point2D(0, 0), new Point2D(3, half), new Point2D(7, half),
                new Point2D(10, 0), new Point2D(7, -half), new Point2D(3, -half)};
    }

    private static Point2D[] transform(Point2D[] eye, double scale, double dx, double dy) {
        return Arrays.stream(eye).map(p -> new Point2D(p.x() * scale + dx, p.y() * scale + dy))
                .toArray(Point2D[]::new);
    }
}
