package com.driveralert.capture;

import java.io.IOException;
import org.bytedeco.opencv.opencv_core.Mat;

/** The monitoring worker owns the source and the frame buffers it uses. */
public interface FrameSource extends AutoCloseable {
    void open() throws IOException;

    /** Writes one BGR frame and returns its monotonic capture timestamp. */
    long read(Mat destination) throws IOException;

    @Override
    void close();
}
