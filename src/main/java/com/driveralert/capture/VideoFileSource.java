package com.driveralert.capture;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Objects;
import java.util.concurrent.TimeUnit;
import org.bytedeco.javacv.FFmpegFrameGrabber;
import org.bytedeco.javacv.Frame;
import org.bytedeco.javacv.FrameGrabber.ImageMode;
import org.bytedeco.javacv.OpenCVFrameConverter;
import org.bytedeco.opencv.opencv_core.Mat;

/** Decodes video with JavaCV's packaged FFmpeg backend. Clip audio is ignored. */
public final class VideoFileSource implements FrameSource {
    private static final long MAX_PLAYBACK_PAUSE = TimeUnit.SECONDS.toNanos(1);
    private final Path path;
    private final boolean paced;
    private FFmpegFrameGrabber grabber;
    private OpenCVFrameConverter.ToMat converter;
    private MediaTimeline timeline;
    private long lastPosition;
    private long deliveredAt;
    private boolean delivered;
    private long decodedFrames;
    private long expectedFrames;

    public VideoFileSource(Path path) {
        this(path, true);
    }

    public VideoFileSource(Path path, boolean paced) {
        this.path = Objects.requireNonNull(path);
        this.paced = paced;
    }

    @Override
    public void open() throws IOException {
        if (grabber != null) {
            throw new IOException("The video source is already open.");
        }
        if (!Files.isRegularFile(path) || !Files.isReadable(path)) {
            throw new IOException("Video file is missing or unreadable: " + path.getFileName());
        }
        grabber = new FFmpegFrameGrabber(path.toFile());
        try {
            grabber.setImageMode(ImageMode.COLOR);
            grabber.setOption("protocol_whitelist", "file");
            grabber.start();
            if (!grabber.hasVideo()) {
                throw new IOException("The selected file has no video stream.");
            }
            timeline = new MediaTimeline(grabber.getVideoFrameRate());
            decodedFrames = 0;
            expectedFrames = 0;
            delivered = false;
            converter = new OpenCVFrameConverter.ToMat();
        } catch (FFmpegFrameGrabber.Exception e) {
            throw new IOException("Could not open the video. Check the format and file integrity.", e);
        }
    }

    @Override
    public FrameTime read(Mat destination) throws IOException, InterruptedException {
        if (grabber == null || converter == null) {
            throw new IOException("The video source is not open.");
        }
        if (Thread.currentThread().isInterrupted()) {
            throw new InterruptedException();
        }
        final Frame decoded;
        try {
            decoded = grabber.grabImage();
        } catch (FFmpegFrameGrabber.Exception e) {
            throw new IOException("Video decoding failed.", e);
        }
        if (Thread.interrupted()) {
            throw new InterruptedException();
        }
        if (decoded == null) {
            if (!delivered) {
                throw new IOException("The file contains no decodable video frames.");
            }
            if (expectedFrames > 0 && decodedFrames < expectedFrames) {
                throw new IOException("Video ended before all declared frames could be decoded. The file may be damaged.");
            }
            return null;
        }
        if (decodedFrames++ == 0) {
            expectedFrames = grabber.getFormatContext().streams(decoded.streamIndex).nb_frames();
        }
        MediaTimeline.Position position = timeline.advance(decoded.timestamp);
        if (delivered && paced) {
            long wait = Math.min(MAX_PLAYBACK_PAUSE, position.nanos() - lastPosition)
                    - (System.nanoTime() - deliveredAt);
            if (wait > 0) {
                TimeUnit.NANOSECONDS.sleep(wait);
            }
        }
        if (decoded.imageWidth <= 0 || decoded.imageHeight <= 0
                || decoded.imageStride < decoded.imageWidth * 3L) {
            throw new IOException("Video frame has invalid BGR dimensions.");
        }
        // JavaCV derives this field from stride, which includes FFmpeg's row padding.
        decoded.imageChannels = 3;
        Mat image = converter.convert(decoded);
        if (image == null || image.empty() || image.channels() != 3) {
            throw new IOException("The decoder could not provide a color video frame.");
        }
        image.copyTo(destination);
        lastPosition = position.nanos();
        deliveredAt = System.nanoTime();
        delivered = true;
        return new FrameTime(position.nanos(), deliveredAt, position.reliable());
    }

    @Override
    public void close() throws IOException {
        try {
            if (converter != null) {
                var opened = converter;
                converter = null;
                opened.close();
            }
        } finally {
            if (grabber != null) {
                var opened = grabber;
                grabber = null;
                opened.release();
            }
        }
    }
}
