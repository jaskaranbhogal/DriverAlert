package com.driveralert.capture;

import java.io.IOException;
import org.bytedeco.opencv.opencv_core.Mat;

/** The monitoring worker owns the source and its frame buffers. */
public interface FrameSource extends AutoCloseable {
    record FrameTime(long observationNanos, long receivedNanos, boolean reliable) {}

    void open() throws IOException;

    /** Writes one BGR frame or returns null at normal end of input. */
    FrameTime read(Mat destination) throws IOException, InterruptedException;

    @Override
    void close() throws IOException;
}
