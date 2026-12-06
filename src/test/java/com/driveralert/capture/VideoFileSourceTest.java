package com.driveralert.capture;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.bytedeco.javacv.FFmpegFrameRecorder;
import org.bytedeco.javacv.OpenCVFrameConverter;
import org.bytedeco.opencv.opencv_core.Mat;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.bytedeco.ffmpeg.global.avcodec.AV_CODEC_ID_MPEG4;
import static org.bytedeco.opencv.global.opencv_core.CV_8UC3;
import static org.junit.jupiter.api.Assertions.*;

class VideoFileSourceTest {
    @TempDir Path directory;

    @Test
    void decodesGeneratedMp4ToBgrReportsEofAndReopens() throws Exception {
        Path clip = directory.resolve("fixture.mp4");
        try (var recorder = new FFmpegFrameRecorder(clip.toFile(), 32, 32);
             var converter = new OpenCVFrameConverter.ToMat();
             var zeros = Mat.zeros(32, 32, CV_8UC3);
             var mat = zeros.asMat()) {
            recorder.setVideoCodec(AV_CODEC_ID_MPEG4);
            recorder.setFrameRate(25);
            recorder.start();
            for (int i = 0; i < 3; i++) {
                recorder.record(converter.convert(mat));
            }
        }

        var video = new VideoFileSource(clip);
        for (int session = 0; session < 2; session++) {
            try (video; var frame = new Mat()) {
                var source = video;
                source.open();
                var first = source.read(frame);
                assertEquals(0, first.observationNanos());
                assertTrue(first.reliable());
                assertEquals(3, frame.channels());
                assertEquals(32, frame.cols());
                assertEquals(40_000_000, source.read(frame).observationNanos());
                assertEquals(80_000_000, source.read(frame).observationNanos());
                assertNull(source.read(frame));
            }
        }
    }

    @Test
    void rejectsMissingAndCorruptFilesAndClosesPartialInitialization() throws Exception {
        try (var missing = new VideoFileSource(directory.resolve("missing.mp4"))) {
            assertTrue(assertThrows(IOException.class, missing::open).getMessage().contains("missing"));
        }
        var broken = Files.writeString(directory.resolve("broken.mp4"), "invalid video");
        try (var corrupt = new VideoFileSource(broken)) {
            assertThrows(IOException.class, corrupt::open);
        }
        Files.delete(broken);
    }
}
