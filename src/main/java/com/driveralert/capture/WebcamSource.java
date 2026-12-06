package com.driveralert.capture;

import java.io.IOException;
import org.bytedeco.opencv.opencv_core.Mat;
import org.bytedeco.opencv.opencv_videoio.VideoCapture;

import static org.bytedeco.opencv.global.opencv_videoio.CAP_PROP_FRAME_HEIGHT;
import static org.bytedeco.opencv.global.opencv_videoio.CAP_PROP_FRAME_WIDTH;

public final class WebcamSource implements FrameSource {
    private static final String OPEN_ERROR =
            "Could not open the default webcam. Check camera permissions and close other apps using it. "
            + "If prompted, allow camera access and start monitoring again.";
    private static final String READ_ERROR =
            "The webcam stopped delivering frames. Check the connection and restart monitoring.";

    private final VideoCapture capture = new VideoCapture();

    @Override
    public void open() throws IOException {
        try {
            if (!capture.open(0)) {
                throw new IOException(OPEN_ERROR);
            }
            // The device may select a different supported mode.
            capture.set(CAP_PROP_FRAME_WIDTH, 640);
            capture.set(CAP_PROP_FRAME_HEIGHT, 480);
        } catch (RuntimeException e) {
            throw new IOException(OPEN_ERROR, e);
        }
    }

    @Override
    public FrameTime read(Mat destination) throws IOException {
        try {
            if (!capture.read(destination) || destination.empty()) {
                throw new IOException(READ_ERROR);
            }
            long now = System.nanoTime();
            return new FrameTime(now, now, true);
        } catch (RuntimeException e) {
            throw new IOException(READ_ERROR, e);
        }
    }

    @Override
    public void close() {
        // Destruction of VideoCapture also releases the device.
        capture.close();
    }
}
