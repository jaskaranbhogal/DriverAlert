package com.driveralert.vision;

import ai.onnxruntime.OrtException;
import com.driveralert.model.VisionSettings.Provider;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Path;
import org.bytedeco.opencv.opencv_core.Mat;
import org.bytedeco.opencv.opencv_core.Rect;
import org.bytedeco.opencv.opencv_core.RectVector;
import org.bytedeco.opencv.opencv_core.Size;
import org.bytedeco.opencv.opencv_objdetect.FaceDetectorYN;

import static org.bytedeco.opencv.global.opencv_imgproc.resize;

public final class ModernVisionProvider implements VisionProvider {
    private final FaceDetectorYN detector;
    private final OnnxImageModel mesh;
    private final boolean lighting;
    private final Size detectorSize = new Size(320, 320);
    private final Size meshSize = new Size(256, 256);
    private final Mat small = new Mat();
    private final Mat boxes = new Mat();
    private final Mat cropped = new Mat();

    public ModernVisionProvider(Path detectorModel, Path meshModel, boolean lighting) throws IOException {
        this.lighting = lighting;
        try {
            detector = FaceDetectorYN.create(detectorModel.toString(), "", detectorSize, .72f, .3f, 500, 0, 0);
        } catch (RuntimeException | LinkageError e) {
            closeBuffers();
            throw e;
        }
        try {
            mesh = new OnnxImageModel(meshModel, "input_12", new long[] {1, 256, 256, 3});
        } catch (IOException | RuntimeException | LinkageError e) {
            detector.close();
            closeBuffers();
            throw e;
        }
    }

    @Override public Provider provider() { return Provider.MODERN; }
    @Override public String version() { return "YuNet 2023mar / Face Mesh V2 float16/1"; }

    @Override public Reading observe(Mat frame, RectVector faces) {
        long start = System.nanoTime();
        resize(frame, small, detectorSize);
        if (lighting) small.convertTo(small, -1, 1.12, 8);
        detector.detect(small, boxes);
        double sx = frame.cols() / 320.0;
        double sy = frame.rows() / 320.0;
        double detectionConfidence = 0;
        for (int row = 0; row < boxes.rows(); row++) {
            try (var index = boxes.createIndexer()) {
                var values = (org.bytedeco.javacpp.indexer.FloatIndexer) index;
                int x = Math.clamp((int) (values.get(row, 0) * sx), 0, frame.cols());
                int y = Math.clamp((int) (values.get(row, 1) * sy), 0, frame.rows());
                int right = Math.clamp((int) ((values.get(row, 0) + values.get(row, 2)) * sx), x, frame.cols());
                int bottom = Math.clamp((int) ((values.get(row, 1) + values.get(row, 3)) * sy), y, frame.rows());
                if (right > x && bottom > y) {
                    try (var rect = new Rect(x, y, right - x, bottom - y)) {
                        long position = faces.size();
                        faces.resize(position + 1);
                        faces.put(position, rect);
                    }
                    detectionConfidence = values.get(row, 14);
                }
            }
        }
        long detectionNanos = System.nanoTime() - start;
        if (faces.size() != 1) return Reading.empty(detectionNanos);
        start = System.nanoTime();
        try (var face = faces.get(0)) {
            if (Math.min(face.width(), face.height()) < 38) return Reading.empty(detectionNanos);
            double side = Math.max(face.width(), face.height()) * 1.45;
            double cx = face.x() + face.width() / 2.0;
            double cy = face.y() + face.height() / 2.0;
            int x = Math.max(0, (int) Math.floor(cx - side / 2));
            int y = Math.max(0, (int) Math.floor(cy - side / 2));
            int w = Math.min(frame.cols(), (int) Math.ceil(cx + side / 2)) - x;
            int h = Math.min(frame.rows(), (int) Math.ceil(cy + side / 2)) - y;
            if (w < 38 || h < 38 || Math.min(w, h) < .75 * Math.max(w, h)) return Reading.empty(detectionNanos);
            try (var region = new Rect(x, y, w, h); var roi = new Mat(frame, region)) {
                resize(roi, cropped, meshSize);
            }
            if (lighting) cropped.convertTo(cropped, -1, 1.12, 8);
            ByteBuffer pixels = cropped.createBuffer();
            var input = mesh.pixels();
            for (int i = 0; i < 256 * 256 * 3; i += 3) {
                input.put(i, (pixels.get(i + 2) & 255) / 255f);
                input.put(i + 1, (pixels.get(i + 1) & 255) / 255f);
                input.put(i + 2, (pixels.get(i) & 255) / 255f);
            }
            try (var output = mesh.run()) {
                double presence = 1 / (1 + Math.exp(-OnnxImageModel.floats(output, "Identity_1").get(0)));
                if (!(presence >= .70)) return rejectedFit(detectionNanos, start);
                var dense = FaceMeshGeometry.project(OnnxImageModel.floats(output, "Identity"), x, y, w, h,
                        frame.cols(), frame.rows());
                var mapped = FaceMeshGeometry.map(dense);
                if (mapped.isEmpty()) return rejectedFit(detectionNanos, start);
                return new Reading(mapped, dense, Math.min(detectionConfidence, presence), detectionNanos,
                        System.nanoTime() - start);
            } catch (OrtException e) {
                throw new IllegalStateException("Face Mesh inference failed", e);
            }
        }
    }

    private static Reading rejectedFit(long detectionNanos, long started) {
        return new Reading(java.util.List.of(), java.util.List.of(), Double.NaN, detectionNanos, System.nanoTime() - started);
    }

    private void closeBuffers() {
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
