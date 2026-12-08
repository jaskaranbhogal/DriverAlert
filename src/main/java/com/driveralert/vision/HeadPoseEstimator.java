package com.driveralert.vision;

import com.driveralert.model.HeadPoseEstimate;
import com.driveralert.model.HeadPoseEstimate.Axes;
import com.driveralert.model.Point2D;
import com.driveralert.model.PoseAngles;
import java.nio.DoubleBuffer;
import java.util.List;
import org.bytedeco.opencv.opencv_core.Mat;

import static org.bytedeco.opencv.global.opencv_calib3d.Rodrigues;
import static org.bytedeco.opencv.global.opencv_calib3d.SOLVEPNP_SQPNP;
import static org.bytedeco.opencv.global.opencv_calib3d.projectPoints;
import static org.bytedeco.opencv.global.opencv_calib3d.solvePnP;
import static org.bytedeco.opencv.global.opencv_core.CV_64F;
import static org.bytedeco.opencv.global.opencv_core.CV_64FC2;
import static org.bytedeco.opencv.global.opencv_core.CV_64FC3;

/** Worker-owned pinhole solve with reusable native buffers. */
public final class HeadPoseEstimator implements AutoCloseable {
    private static final int[] INDICES = {30, 8, 36, 45, 48, 54};
    private static final double[] FACE = {
        0, 0, 0,        0, 65, 15,
        -45, -35, 25,   45, -35, 25,
        -30, 28, 20,    30, 28, 20
    };
    private static final int[] MESH_INDICES = {1, 152, 127, 356, 50, 280};
    // MediaPipe v0.10.18 canonical face, in mm relative to vertex 1 with +y down and +z away.
    private static final double[] MESH_FACE = {
        0, 0, 0,                  0, 82.76513, 32.11112,
        -77.43095, -34.91864, 94.80771,   77.43095, -34.91864, 94.80771,
        -47.65501, -4.25311, 39.40972,    47.65501, -4.25311, 39.40972
    };
    private static final double[] AXES = {0, 0, 0, 40, 0, 0, 0, 40, 0, 0, 0, 40};

    private final Mat meshObject = new Mat(6, 1, CV_64FC3);
    private final Mat object = new Mat(6, 1, CV_64FC3);
    private final Mat image = new Mat(6, 1, CV_64FC2);
    private final Mat camera = new Mat(3, 3, CV_64F);
    private final Mat distortion = new Mat(1, 5, CV_64F);
    private final Mat rotation = new Mat();
    private final Mat translation = new Mat();
    private final Mat matrix = new Mat();
    private final Mat reprojected = new Mat();
    private final Mat axisObject = new Mat(4, 1, CV_64FC3);
    private final Mat axisImage = new Mat();

    public HeadPoseEstimator() {
        doubles(object).put(FACE);
        doubles(meshObject).put(MESH_FACE);
        doubles(axisObject).put(AXES);
        doubles(distortion).put(new double[5]);
    }

    static double[] referencePoints() {
        return FACE.clone();
    }

    static int[] landmarkIndices() {
        return INDICES.clone();
    }

    /** Returns null when the landmarks or solved projection cannot support a pose. */
    public HeadPoseEstimate estimate(List<LandmarkDetector.Landmark> landmarks, int width, int height) {
        return estimate(landmarks, width, height, false);
    }

    public HeadPoseEstimate estimateMesh(List<LandmarkDetector.Landmark> dense, int width, int height) {
        return estimate(dense, width, height, true);
    }

    private HeadPoseEstimate estimate(List<LandmarkDetector.Landmark> landmarks, int width, int height, boolean mesh) {
        int expected = mesh ? 478 : LandmarkDetector.LANDMARK_COUNT;
        if (landmarks == null || landmarks.size() != expected || width <= 0 || height <= 0) {
            return null;
        }
        var coordinates = doubles(image);
        int[] indices = mesh ? MESH_INDICES : INDICES;
        Mat objectPoints = mesh ? meshObject : object;
        for (int index : indices) {
            var point = landmarks.get(index);
            if (point == null || !Float.isFinite(point.x()) || !Float.isFinite(point.y())
                    || point.x() < 0 || point.y() < 0 || point.x() >= width || point.y() >= height) {
                return null;
            }
            coordinates.put(point.x()).put(point.y());
        }
        double eyeX = coordinates.get(6) - coordinates.get(4);
        double eyeY = coordinates.get(7) - coordinates.get(5);
        double span = Math.hypot(eyeX, eyeY);
        if (span < Math.max(24, .045 * Math.min(width, height))) {
            return null;
        }
        double chinX = coordinates.get(2) - coordinates.get(0);
        double chinY = coordinates.get(3) - coordinates.get(1);
        double perpendicular = (eyeX * chinY - eyeY * chinX) / span;
        double mouthSpan = Math.hypot(coordinates.get(10) - coordinates.get(8),
                coordinates.get(11) - coordinates.get(9));
        if (perpendicular < .18 * span || mouthSpan < .18 * span) {
            return null;
        }

        double focal = Math.max(width, height);
        doubles(camera).put(new double[] {focal, 0, (width - 1) / 2.0,
                0, focal, (height - 1) / 2.0, 0, 0, 1});
        if (!solvePnP(objectPoints, image, camera, distortion, rotation, translation, false, SOLVEPNP_SQPNP)) {
            return null;
        }
        Rodrigues(rotation, matrix);
        var r = doubles(matrix);
        double depth = doubles(translation).get(2);
        if (!inFront(mesh ? MESH_FACE : FACE, r, depth) || !inFront(AXES, r, depth)) {
            return null;
        }

        double horizontal = Math.hypot(r.get(0), r.get(3));
        var angles = new PoseAngles(Math.toDegrees(Math.atan2(r.get(7), r.get(8))),
                Math.toDegrees(Math.atan2(-r.get(6), horizontal)), Math.toDegrees(Math.atan2(r.get(3), r.get(0))));
        if (!angles.finite() || Math.abs(angles.pitch()) >= 80 || Math.abs(angles.yaw()) >= 80) {
            return null;
        }
        projectPoints(objectPoints, rotation, translation, camera, distortion, reprojected);
        var projection = doubles(reprojected);
        double squared = 0;
        for (int i = 0; i < indices.length * 2; i++) {
            double error = coordinates.get(i) - projection.get(i);
            squared += error * error;
        }
        double error = Math.sqrt(squared / indices.length) / span;
        if (!Double.isFinite(error)) {
            return null;
        }

        projectPoints(axisObject, rotation, translation, camera, distortion, axisImage);
        var axes = doubles(axisImage);
        for (int i = 0; i < 8; i++) {
            if (!Double.isFinite(axes.get(i))) {
                return null;
            }
        }
        return new HeadPoseEstimate(angles, error,
                new Axes(point(axes, 0), point(axes, 2), point(axes, 4), point(axes, 6)));
    }

    private static boolean inFront(double[] points, DoubleBuffer rotation, double depth) {
        for (int i = 0; i < points.length; i += 3) {
            double z = rotation.get(6) * points[i] + rotation.get(7) * points[i + 1]
                    + rotation.get(8) * points[i + 2] + depth;
            if (!(z > 0) || !Double.isFinite(z)) {
                return false;
            }
        }
        return true;
    }

    private static Point2D point(DoubleBuffer coordinates, int index) {
        return new Point2D(coordinates.get(index), coordinates.get(index + 1));
    }

    private static DoubleBuffer doubles(Mat mat) {
        return mat.createBuffer();
    }

    @Override public void close() {
        axisImage.close();
        axisObject.close();
        reprojected.close();
        matrix.close();
        translation.close();
        rotation.close();
        distortion.close();
        camera.close();
        image.close();
        meshObject.close();
        object.close();
    }
}
