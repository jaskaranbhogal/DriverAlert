package com.driveralert.vision;

import ai.onnxruntime.OrtException;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import org.bytedeco.opencv.opencv_core.Mat;
import org.bytedeco.opencv.opencv_core.Size;

import static org.bytedeco.opencv.global.opencv_imgproc.resize;

public final class PhoneDetector implements AutoCloseable {
    private static final int SIZE = 416;
    private static final int ROW_LENGTH = 85;
    private static final int ROW_COUNT = 3549;
    private static final int PHONE_CLASS = 67;
    private static final int[] STRIDES = {8, 16, 32};
    private final OnnxImageModel model;
    private final Mat resized;
    private final Size dimensions;

    public PhoneDetector(Path path) throws IOException {
        model = new OnnxImageModel(path, "images", new long[] {1, 3, SIZE, SIZE});
        resized = new Mat();
        dimensions = new Size();
    }

    public List<PhoneDetection> detect(Mat frame, double threshold) {
        double scale = Math.min(SIZE / (double) frame.cols(), SIZE / (double) frame.rows());
        int width = Math.max(1, (int) (frame.cols() * scale));
        int height = Math.max(1, (int) (frame.rows() * scale));
        dimensions.width(width).height(height);
        resize(frame, resized, dimensions);
        ByteBuffer bytes = resized.createBuffer();
        var input = model.pixels();
        int plane = SIZE * SIZE;
        for (int channel = 0; channel < 3; channel++) {
            for (int y = 0; y < SIZE; y++) {
                for (int x = 0; x < SIZE; x++) {
                    int value = y < height && x < width ? bytes.get((y * width + x) * 3 + channel) & 255 : 114;
                    input.put(channel * plane + y * SIZE + x, value);
                }
            }
        }
        try (var output = model.run()) {
            return decode(OnnxImageModel.floats(output, "output"), frame.cols(), frame.rows(), scale, threshold);
        } catch (OrtException e) {
            throw new IllegalStateException("YOLOX inference failed", e);
        }
    }

    public static List<PhoneDetection> decode(FloatBuffer values, int width, int height, double scale, double threshold) {
        if (values.remaining() != ROW_COUNT * ROW_LENGTH || !(scale > 0)) {
            throw new IllegalArgumentException("Unexpected YOLOX-Nano output shape or input scale.");
        }
        var candidates = new ArrayList<PhoneDetection>();
        int i = 0;
        for (int stride : STRIDES) {
            for (int y = 0; y < SIZE / stride; y++) {
                for (int x = 0; x < SIZE / stride; x++, i += ROW_LENGTH) {
                    double objectness = values.get(i + 4);
                    double classConfidence = values.get(i + 5 + PHONE_CLASS);
                    double confidence = objectness * classConfidence;
                    if (!(objectness >= 0 && objectness <= 1 && classConfidence >= 0 && classConfidence <= 1)
                            || !(confidence >= threshold && confidence <= 1) || !bestClass(values, i, classConfidence)) continue;
                    double cx = (values.get(i) + x) * stride / scale;
                    double cy = (values.get(i + 1) + y) * stride / scale;
                    double w = Math.exp(values.get(i + 2)) * stride / scale;
                    double h = Math.exp(values.get(i + 3)) * stride / scale;
                    if (!Double.isFinite(cx + cy + w + h)) continue;
                    double left = Math.clamp(cx - w / 2, 0, width);
                    double top = Math.clamp(cy - h / 2, 0, height);
                    double right = Math.clamp(cx + w / 2, 0, width);
                    double bottom = Math.clamp(cy + h / 2, 0, height);
                    if (right - left >= 4 && bottom - top >= 4) {
                        candidates.add(new PhoneDetection(left, top, right, bottom, confidence));
                    }
                }
            }
        }
        candidates.sort(Comparator.comparingDouble(PhoneDetection::confidence).reversed());
        var kept = new ArrayList<PhoneDetection>();
        for (var candidate : candidates) {
            if (kept.stream().noneMatch(box -> box.overlap(candidate) > .45)) kept.add(candidate);
            if (kept.size() == 16) break;
        }
        return List.copyOf(kept);
    }

    private static boolean bestClass(FloatBuffer rows, int row, double phoneConfidence) {
        for (int c = 0; c < 80; c++) {
            if (rows.get(row + 5 + c) > phoneConfidence) return false;
        }
        return true;
    }

    @Override public void close() {
        dimensions.close();
        resized.close();
        model.close();
    }
}
