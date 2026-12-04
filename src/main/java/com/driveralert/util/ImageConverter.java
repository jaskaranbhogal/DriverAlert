package com.driveralert.util;

import java.nio.ByteBuffer;
import org.bytedeco.opencv.opencv_core.Mat;

import static org.bytedeco.opencv.global.opencv_imgproc.COLOR_BGR2BGRA;
import static org.bytedeco.opencv.global.opencv_imgproc.cvtColor;

public final class ImageConverter {
    private ImageConverter() {}

    public static final class Preview {
        private final int width;
        private final int height;
        private final ByteBuffer pixels;

        private Preview(int width, int height, byte[] pixels) {
            this.width = width;
            this.height = height;
            this.pixels = ByteBuffer.wrap(pixels).asReadOnlyBuffer();
        }

        public int width() {
            return width;
        }

        public int height() {
            return height;
        }

        public ByteBuffer pixels() {
            return pixels.asReadOnlyBuffer();
        }
    }

    /** Copies pixels into a Java-owned buffer before the worker reuses the frame. */
    public static Preview copy(Mat frame, Mat bgra) {
        cvtColor(frame, bgra, COLOR_BGR2BGRA);
        int width = bgra.cols();
        int height = bgra.rows();
        byte[] pixels = new byte[Math.multiplyExact(Math.multiplyExact(width, height), 4)];
        try (var data = bgra.data()) {
            data.get(pixels);
        }
        return new Preview(width, height, pixels);
    }
}
