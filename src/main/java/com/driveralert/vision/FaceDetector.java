package com.driveralert.vision;

import java.io.IOException;
import java.nio.file.Path;
import org.bytedeco.opencv.opencv_core.Mat;
import org.bytedeco.opencv.opencv_core.RectVector;
import org.bytedeco.opencv.opencv_core.Size;
import org.bytedeco.opencv.opencv_objdetect.CascadeClassifier;

import static org.bytedeco.opencv.global.opencv_imgproc.COLOR_BGR2GRAY;
import static org.bytedeco.opencv.global.opencv_imgproc.cvtColor;
import static org.bytedeco.opencv.global.opencv_imgproc.equalizeHist;

public final class FaceDetector implements AutoCloseable {
    private final CascadeClassifier classifier;

    public FaceDetector(Path path) throws IOException {
        try {
            classifier = new CascadeClassifier(path.toString());
            if (classifier.empty()) {
                classifier.close();
                throw new IOException("OpenCV could not load the face cascade: " + path);
            }
        } catch (RuntimeException e) {
            throw new IOException("OpenCV could not load the face cascade: " + path, e);
        }
    }

    public void detect(Mat frame, Mat grayscale, RectVector faces) {
        detect(frame, grayscale, faces, false);
    }

    public void detect(Mat frame, Mat grayscale, RectVector faces, boolean retryMiss) {
        if (frame.empty() || frame.channels() != 3) {
            throw new IllegalArgumentException("Face detection requires a non-empty BGR frame.");
        }
        cvtColor(frame, grayscale, COLOR_BGR2GRAY);
        equalizeHist(grayscale, grayscale);
        classifier.detectMultiScale(grayscale, faces);
        if (retryMiss && faces.empty()) {
            // Search intermediate face sizes on the current frame after a face briefly drops out.
            try (var size = new Size()) {
                classifier.detectMultiScale(grayscale, faces, 1.05, 3, 0, size, size);
            }
        }
    }

    @Override
    public void close() {
        classifier.close();
    }
}
