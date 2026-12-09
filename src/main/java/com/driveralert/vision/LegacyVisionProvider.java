package com.driveralert.vision;

import com.driveralert.model.VisionSettings.Provider;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import org.bytedeco.opencv.opencv_core.Mat;
import org.bytedeco.opencv.opencv_core.RectVector;

public final class LegacyVisionProvider implements VisionProvider {
    private final FaceDetector detector;
    private final LandmarkDetector landmarks;
    private final Mat gray;
    private boolean previouslyOneFace;

    public LegacyVisionProvider(Path face, Path model) throws IOException {
        detector = new FaceDetector(face);
        try {
            landmarks = new LandmarkDetector(model);
        } catch (IOException | RuntimeException | LinkageError e) {
            detector.close();
            throw e;
        }
        gray = new Mat();
    }

    @Override public Provider provider() { return Provider.LEGACY; }
    public static final String MODEL_VERSION = "Haar alt2 / LBF 7523caa";
    @Override public String version() { return MODEL_VERSION; }

    @Override public void reset() { previouslyOneFace = false; }

    @Override public Reading observe(Mat frame, RectVector faces) {
        long start = System.nanoTime();
        detector.detect(frame, gray, faces, previouslyOneFace);
        previouslyOneFace = faces.size() == 1;
        long duration = System.nanoTime() - start;
        if (!previouslyOneFace) return Reading.empty(duration);
        start = System.nanoTime();
        var points = landmarks.fit(frame, faces);
        return new Reading(points, List.of(), Double.NaN, duration, System.nanoTime() - start);
    }

    @Override public void close() {
        gray.close();
        landmarks.close();
        detector.close();
    }
}
