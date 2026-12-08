package com.driveralert.vision;

import com.driveralert.model.VisionSettings.Provider;
import java.io.IOException;
import java.util.List;
import org.bytedeco.opencv.opencv_core.Mat;
import org.bytedeco.opencv.opencv_core.RectVector;

public interface VisionProvider extends AutoCloseable {
    record Reading(List<LandmarkDetector.Landmark> mapped, List<LandmarkDetector.Landmark> dense, double quality,
                   long detectionNanos, long landmarkNanos, Diagnostics diagnostics) {
        public Reading(List<LandmarkDetector.Landmark> mapped, List<LandmarkDetector.Landmark> dense, double quality,
                       long detectionNanos, long landmarkNanos) {
            this(mapped, dense, quality, detectionNanos, landmarkNanos, Diagnostics.EMPTY);
        }
        static Reading empty(long detectionNanos) {
            return new Reading(List.of(), List.of(), Double.NaN, detectionNanos, 0);
        }
    }

    record Diagnostics(FaceRegion crop, double detectorConfidence, double presence, String reason,
                       boolean recovering, boolean subjectChanged) {
        public static final Diagnostics EMPTY = new Diagnostics(null, Double.NaN, Double.NaN, "", false, false);
    }

    Provider provider();
    String version();
    Reading observe(Mat frame, RectVector faces);
    default Reading observe(Mat frame, RectVector faces, long timestamp) { return observe(frame, faces); }
    default void reset() {}
    @Override void close();

    @FunctionalInterface
    interface Factory {
        VisionProvider open() throws IOException;
    }

    record Selection(VisionProvider active, String detail) {}

    static Selection select(Provider choice, Factory modern, Factory legacy) throws IOException {
        if (choice == Provider.LEGACY) return new Selection(legacy.open(), "Haar/LBF selected");
        try {
            return new Selection(modern.open(), "YuNet / Face Mesh V2");
        } catch (IOException | RuntimeException | LinkageError unavailable) {
            try {
                return new Selection(legacy.open(), "Modern provider unavailable · " + unavailable.getMessage());
            } catch (IOException fallback) {
                fallback.addSuppressed(unavailable);
                throw fallback;
            }
        }
    }
}
