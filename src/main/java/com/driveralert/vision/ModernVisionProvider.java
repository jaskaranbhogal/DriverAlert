package com.driveralert.vision;

import ai.onnxruntime.OrtException;
import com.driveralert.model.VisionSettings.Provider;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.DoubleBuffer;
import java.nio.file.Path;
import java.util.List;
import org.bytedeco.javacpp.indexer.FloatIndexer;
import org.bytedeco.opencv.opencv_core.Mat;
import org.bytedeco.opencv.opencv_core.Rect;
import org.bytedeco.opencv.opencv_core.RectVector;
import org.bytedeco.opencv.opencv_core.Scalar;
import org.bytedeco.opencv.opencv_core.Size;
import org.bytedeco.opencv.opencv_objdetect.FaceDetectorYN;

import static org.bytedeco.opencv.global.opencv_core.BORDER_CONSTANT;
import static org.bytedeco.opencv.global.opencv_core.CV_64F;
import static org.bytedeco.opencv.global.opencv_imgproc.INTER_LINEAR;
import static org.bytedeco.opencv.global.opencv_imgproc.WARP_INVERSE_MAP;
import static org.bytedeco.opencv.global.opencv_imgproc.warpAffine;

public final class ModernVisionProvider implements VisionProvider {
    private static final int DETECTOR_SIDE = 320;
    private static final int MESH_SIDE = 256;
    private static final double MINIMUM_PRESENCE = .70;

    private final FaceDetectorYN detector;
    private final OnnxImageModel mesh;
    private final boolean lighting;
    private final FaceTrack track = new FaceTrack();
    private final Size detectorSize = new Size(DETECTOR_SIDE, DETECTOR_SIDE);
    private final Size meshSize = new Size(MESH_SIDE, MESH_SIDE);
    private final Mat small = new Mat();
    private final Mat boxes = new Mat();
    private final Mat cropped = new Mat();
    private final Mat transform = new Mat(2, 3, CV_64F);
    private final Scalar border = new Scalar(0, 0, 0, 0);
    private long previousTime;
    private int previousWidth;
    private int previousHeight;

    public ModernVisionProvider(Path detectorModel, Path meshModel, boolean lighting) throws IOException {
        this.lighting = lighting;
        try {
            detector = FaceDetectorYN.create(detectorModel.toString(), "", detectorSize, .72f, .3f, 500, 0, 0);
        } catch (RuntimeException | LinkageError e) {
            closeBuffers();
            throw e;
        }
        try {
            mesh = new OnnxImageModel(meshModel, "input_12", new long[] {1, MESH_SIDE, MESH_SIDE, 3});
        } catch (IOException | RuntimeException | LinkageError e) {
            detector.close();
            closeBuffers();
            throw e;
        }
    }

    @Override public Provider provider() { return Provider.MODERN; }
    public static final String MODEL_VERSION = "YuNet 2023mar / Face Mesh V2 float16/1";
    @Override public String version() { return MODEL_VERSION; }
    @Override public void reset() { track.reset(); }

    @Override public Reading observe(Mat frame, RectVector faces) {
        return observe(frame, faces, System.nanoTime());
    }

    @Override public Reading observe(Mat frame, RectVector faces, long timestamp) {
        faces.resize(0);
        if (timestamp <= previousTime || timestamp - previousTime > 250_000_000
                || frame.cols() != previousWidth || frame.rows() != previousHeight) reset();
        previousTime = timestamp;
        previousWidth = frame.cols();
        previousHeight = frame.rows();

        var crop = track.crop();
        FaceRegion detected = null;
        boolean changed = false;
        double score = Double.NaN;
        long detectionNanos = 0;
        if (track.shouldDetect(timestamp)) {
            long start = System.nanoTime();
            var detection = detect(frame, faces);
            track.detected(timestamp);
            detectionNanos = System.nanoTime() - start;
            score = detection.score();
            if (track.ambiguous(faces.size())) {
                return rejected(detectionNanos, 0, null, score, Double.NaN, "Multiple faces", false, true);
            }
            detected = detection.region();
            if (detected != null && (crop == null || !crop.agrees(detected))) {
                changed = crop != null;
                reset();
                track.detected(timestamp);
                crop = detected;
            }
        }
        if (crop == null) {
            String reason = faces.empty() ? "No detectable face" : "Detector face too small";
            return rejected(detectionNanos, 0, null, score, Double.NaN, reason, false, false);
        }

        long start = System.nanoTime();
        var fit = fit(frame, crop);
        // If the current detector box agrees with the track but its predicted crop failed, try the
        // detector crop once. A detector miss during a turn can still be recovered by a fresh mesh.
        if (fit.region() == null && detected != null && crop != detected) {
            crop = detected;
            fit = fit(frame, crop);
        }
        long landmarkNanos = System.nanoTime() - start;
        if (fit.region() == null) {
            track.missed(timestamp);
            return rejected(detectionNanos, landmarkNanos, crop, score, fit.presence(), fit.reason(), track.recovering(), changed);
        }
        track.fitted(fit.region(), fit.presence(), timestamp);
        faces.resize(0);
        var outline = track.crop();
        double side = outline.side() / 1.55;
        double half = side / 2 * (Math.abs(Math.cos(outline.angle())) + Math.abs(Math.sin(outline.angle())));
        append(faces, frame, outline.x() - half, outline.y() - half, outline.x() + half, outline.y() + half);
        return new Reading(FaceMeshGeometry.map(fit.points()), fit.points(), fit.presence(), detectionNanos,
                landmarkNanos, new Diagnostics(crop, score, fit.presence(), "", false, changed));
    }

    private record Detection(FaceRegion region, double score) {}

    private Detection detect(Mat frame, RectVector faces) {
        double side = Math.max(frame.cols(), frame.rows());
        var letterbox = new FaceRegion(frame.cols() / 2.0, frame.rows() / 2.0, side, 0);
        sample(frame, small, detectorSize, letterbox);
        detector.detect(small, boxes);
        FaceRegion region = null;
        double score = Double.NaN;
        if (boxes.empty()) return new Detection(null, score);
        double scale = side / DETECTOR_SIDE;
        double offsetX = letterbox.x() - side / 2;
        double offsetY = letterbox.y() - side / 2;
        try (FloatIndexer values = boxes.createIndexer()) {
            for (int row = 0; row < boxes.rows(); row++) {
                double x = values.get(row, 0) * scale + offsetX;
                double y = values.get(row, 1) * scale + offsetY;
                double w = values.get(row, 2) * scale;
                double h = values.get(row, 3) * scale;
                if (!append(faces, frame, x, y, x + w, y + h)) continue;
                score = Double.isNaN(score) ? values.get(row, 14) : Math.max(score, values.get(row, 14));
                if (Math.min(w, h) < 38) continue;
                double dx = values.get(row, 6) - values.get(row, 4);
                double dy = values.get(row, 7) - values.get(row, 5);
                double angle = dx < 0 ? Math.atan2(-dy, -dx) : Math.atan2(dy, dx);
                region = new FaceRegion(x + w / 2, y + h / 2, Math.max(w, h) * 1.55, angle);
            }
        }
        return new Detection(region, score);
    }

    private record Fit(List<LandmarkDetector.Landmark> points, FaceRegion region, double presence, String reason) {}

    private Fit fit(Mat frame, FaceRegion crop) {
        sample(frame, cropped, meshSize, crop);
        ByteBuffer pixels = cropped.createBuffer();
        var input = mesh.pixels();
        for (int i = 0; i < MESH_SIDE * MESH_SIDE * 3; i += 3) {
            input.put(i, (pixels.get(i + 2) & 255) / 255f);
            input.put(i + 1, (pixels.get(i + 1) & 255) / 255f);
            input.put(i + 2, (pixels.get(i) & 255) / 255f);
        }
        try (var output = mesh.run()) {
            double presence = 1 / (1 + Math.exp(-OnnxImageModel.floats(output, "Identity_1").get(0)));
            if (!(presence >= MINIMUM_PRESENCE)) return new Fit(List.of(), null, presence, "Low mesh presence");
            var points = FaceMeshGeometry.project(OnnxImageModel.floats(output, "Identity"), crop, frame.cols(), frame.rows());
            var region = FaceRegion.fromMesh(points);
            if (region == null || !crop.agrees(region)) {
                return new Fit(List.of(), null, presence, "Missing or inconsistent face anchors");
            }
            return new Fit(points, region, presence, "");
        } catch (OrtException e) {
            throw new IllegalStateException("Face Mesh inference failed", e);
        }
    }

    private void sample(Mat frame, Mat result, Size size, FaceRegion region) {
        double pixel = region.side() / size.width();
        double cos = Math.cos(region.angle()) * pixel;
        double sin = Math.sin(region.angle()) * pixel;
        double half = region.side() / 2;
        DoubleBuffer map = transform.createBuffer();
        map.put(0, cos).put(1, -sin).put(2, region.sourceX(-half, -half));
        map.put(3, sin).put(4, cos).put(5, region.sourceY(-half, -half));
        warpAffine(frame, result, transform, size, INTER_LINEAR | WARP_INVERSE_MAP, BORDER_CONSTANT, border);
        if (lighting) result.convertTo(result, -1, 1.12, 8);
    }

    private static boolean append(RectVector faces, Mat frame, double x, double y, double right, double bottom) {
        int left = Math.clamp((int) Math.floor(x), 0, frame.cols());
        int top = Math.clamp((int) Math.floor(y), 0, frame.rows());
        int width = Math.clamp((int) Math.ceil(right), left, frame.cols()) - left;
        int height = Math.clamp((int) Math.ceil(bottom), top, frame.rows()) - top;
        if (width == 0 || height == 0) return false;
        try (var rect = new Rect(left, top, width, height)) {
            long index = faces.size();
            faces.resize(index + 1);
            faces.put(index, rect);
        }
        return true;
    }

    private static Reading rejected(long detection, long fit, FaceRegion crop, double score, double presence,
                                    String reason, boolean recovering, boolean subjectChanged) {
        return new Reading(List.of(), List.of(), Double.NaN, detection, fit,
                new Diagnostics(crop, score, presence, reason, recovering, subjectChanged));
    }

    private void closeBuffers() {
        border.close();
        transform.close();
        cropped.close();
        boxes.close();
        small.close();
        meshSize.close();
        detectorSize.close();
    }

    @Override public void close() {
        mesh.close();
        detector.close();
        closeBuffers();
    }
}
