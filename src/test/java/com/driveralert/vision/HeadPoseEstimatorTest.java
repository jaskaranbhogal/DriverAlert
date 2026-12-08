package com.driveralert.vision;

import com.driveralert.model.PoseAngles;
import com.driveralert.vision.LandmarkDetector.Landmark;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.*;

class HeadPoseEstimatorTest {
    @ParameterizedTest
    @CsvSource({"640,480,0,0,0", "640,480,20,0,0", "640,480,0,27,0", "640,480,0,-27,0",
            "640,480,0,0,24", "1280,720,-17,28,-19", "720,1280,14,-23,17"})
    void recoversKnownAnglesAndProjection(int width, int height, double pitch, double yaw, double roll) {
        var angles = new PoseAngles(pitch, yaw, roll);
        var points = project(width, height, angles, 550);
        try (var estimator = new HeadPoseEstimator()) {
            var result = estimator.estimate(points, width, height);
            assertNotNull(result);
            assertEquals(pitch, result.angles().pitch(), .02);
            assertEquals(yaw, result.angles().yaw(), .02);
            assertEquals(roll, result.angles().roll(), .02);
            assertEquals(0, result.normalizedError(), 2e-5);
            assertEquals(points.get(30).x(), result.axes().origin().x(), .001);
            assertEquals(points.get(30).y(), result.axes().origin().y(), .001);
            if (roll == 0 && yaw == 0) {
                assertTrue(result.axes().x().x() > result.axes().origin().x());
                assertTrue(result.axes().y().y() > result.axes().origin().y());
                if (pitch > 0) assertTrue(result.axes().z().y() < result.axes().origin().y());
            }
        }
    }

    @Test
    void rejectsSmallDegenerateAndUnavailableLandmarks() {
        try (var estimator = new HeadPoseEstimator()) {
            assertNull(estimator.estimate(null, 640, 480));
            assertNull(estimator.estimate(List.of(), 640, 480));
            assertNull(estimator.estimate(project(640, 480, PoseAngles.ZERO, 5000), 640, 480));
            assertNull(estimator.estimate(Collections.nCopies(68, new Landmark(100, 100)), 640, 480));
            var face = project(640, 480, PoseAngles.ZERO, 550);
            assertNull(estimator.estimate(face, 0, 480));
            face.set(30, new Landmark(Float.NaN, 200));
            assertNull(estimator.estimate(face, 640, 480));
            face.set(30, null);
            assertNull(estimator.estimate(face, 640, 480));
            face.set(30, new Landmark(-1, 200));
            assertNull(estimator.estimate(face, 640, 480));
        }
    }

    @Test
    void reportsNormalizedErrorForInconsistentCorrespondences() {
        var face = project(640, 480, PoseAngles.ZERO, 550);
        face.set(30, new Landmark(370, 220));
        try (var estimator = new HeadPoseEstimator()) {
            var noisy = estimator.estimate(face, 640, 480);
            assertNotNull(noisy);
            assertTrue(noisy.normalizedError() > .08);
        }
    }

    @Test
    void meshPoseUsesTempleAndCheekAnchorsWithoutEyesOrMouth() {
        var angles = new PoseAngles(14, -32, 19);
        double[] face = {
            0, 0, 0, 0, 82.76513, 32.11112,
            -77.43095, -34.91864, 94.80771, 77.43095, -34.91864, 94.80771,
            -47.65501, -4.25311, 39.40972, 47.65501, -4.25311, 39.40972
        };
        var dense = project(640, 480, angles, 550, 478, face, new int[] {1, 152, 127, 356, 50, 280});
        try (var estimator = new HeadPoseEstimator()) {
            var result = estimator.estimateMesh(dense, 640, 480);
            assertNotNull(result);
            assertEquals(angles.pitch(), result.angles().pitch(), .02);
            assertEquals(angles.yaw(), result.angles().yaw(), .02);
            assertEquals(angles.roll(), result.angles().roll(), .02);
            dense.set(127, null);
            assertNull(estimator.estimateMesh(dense, 640, 480));
        }
    }

    private static List<Landmark> project(int width, int height, PoseAngles angles, double depth) {
        return project(width, height, angles, depth, 68, HeadPoseEstimator.referencePoints(),
                HeadPoseEstimator.landmarkIndices());
    }

    private static List<Landmark> project(int width, int height, PoseAngles angles, double depth, int size,
                                          double[] face, int[] indices) {
        // Forward-project independently by applying the three rotations in order.
        double p = Math.toRadians(angles.pitch());
        double y = Math.toRadians(angles.yaw());
        double r = Math.toRadians(angles.roll());
        var landmarks = new ArrayList<Landmark>(Collections.nCopies(size, null));
        for (int i = 0; i < indices.length; i++) {
            double x0 = face[3 * i];
            double y0 = face[3 * i + 1];
            double z0 = face[3 * i + 2];
            double y1 = Math.cos(p) * y0 - Math.sin(p) * z0;
            double z1 = Math.sin(p) * y0 + Math.cos(p) * z0;
            double x2 = Math.cos(y) * x0 + Math.sin(y) * z1;
            double z2 = -Math.sin(y) * x0 + Math.cos(y) * z1;
            double x3 = Math.cos(r) * x2 - Math.sin(r) * y1;
            double y3 = Math.sin(r) * x2 + Math.cos(r) * y1;
            double u = Math.max(width, height) * (x3 + 8) / (z2 + depth) + (width - 1) / 2.0;
            double v = Math.max(width, height) * (y3 - 12) / (z2 + depth) + (height - 1) / 2.0;
            landmarks.set(indices[i], new Landmark((float) u, (float) v));
        }
        return landmarks;
    }
}
