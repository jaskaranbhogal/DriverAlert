package com.driveralert.vision;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.bytedeco.opencv.opencv_core.Mat;
import org.bytedeco.opencv.opencv_core.Point2fVectorVector;
import org.bytedeco.opencv.opencv_core.RectVector;
import org.bytedeco.opencv.opencv_face.Facemark;
import org.bytedeco.opencv.opencv_face.FacemarkLBF;

public final class LandmarkDetector implements AutoCloseable {
    public static final int LANDMARK_COUNT = 68;
    public static final int FIRST_EYE_START = 36;
    public static final int SECOND_EYE_START = 42;
    public static final int EYE_POINT_COUNT = 6;

    public record Landmark(float x, float y) {}

    private final Facemark facemark;

    public LandmarkDetector(Path path) throws IOException {
        Facemark model = FacemarkLBF.create();
        try {
            if (model == null || model.isNull()) {
                throw new IllegalStateException("Could not create LBF Facemark.");
            }
            model.loadModel(path.toString());
        } catch (RuntimeException e) {
            if (model != null) {
                model.close();
            }
            throw new IOException("OpenCV could not load the LBF landmark model: " + path, e);
        }
        facemark = model;
    }

    public List<Landmark> fit(Mat frame, RectVector faces) {
        if (frame.empty() || frame.channels() != 3 || faces.size() != 1) {
            return List.of();
        }
        try (var output = new Point2fVectorVector()) {
            if (!facemark.fit(frame, faces, output) || output.size() != 1) {
                return List.of();
            }
            try (var points = output.get(0)) {
                if (points.size() != LANDMARK_COUNT) {
                    return List.of();
                }
                var landmarks = new ArrayList<Landmark>(LANDMARK_COUNT);
                for (int i = 0; i < LANDMARK_COUNT; i++) {
                    try (var point = points.get(i)) {
                        landmarks.add(new Landmark(point.x(), point.y()));
                    }
                }
                int width = frame.cols();
                int height = frame.rows();
                if (usable(landmarks, width, height)) {
                    return List.copyOf(landmarks);
                }
                landmarks.replaceAll(point -> inFrame(point, width, height) ? point : null);
                return Collections.unmodifiableList(landmarks);
            }
        }
    }

    static boolean usable(List<Landmark> points, int width, int height) {
        if (points.size() != LANDMARK_COUNT) {
            return false;
        }
        for (Landmark point : points) {
            if (!inFrame(point, width, height)) {
                return false;
            }
        }
        return hasEyeWidth(points, FIRST_EYE_START) && hasEyeWidth(points, SECOND_EYE_START);
    }

    private static boolean inFrame(Landmark point, int width, int height) {
        return point != null && Float.isFinite(point.x()) && Float.isFinite(point.y())
                && point.x() >= 0 && point.x() < width && point.y() >= 0 && point.y() < height;
    }

    private static boolean hasEyeWidth(List<Landmark> points, int eyeStart) {
        Landmark first = points.get(eyeStart);
        Landmark opposite = points.get(eyeStart + 3);
        return Math.hypot(first.x() - opposite.x(), first.y() - opposite.y()) >= 1;
    }

    @Override
    public void close() {
        facemark.close();
    }
}
