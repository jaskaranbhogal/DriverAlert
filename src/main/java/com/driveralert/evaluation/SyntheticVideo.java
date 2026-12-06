package com.driveralert.evaluation;

import java.awt.Color;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferByte;
import java.io.IOException;
import java.nio.file.Path;
import org.bytedeco.javacv.FFmpegFrameRecorder;
import org.bytedeco.javacv.OpenCVFrameConverter;
import org.bytedeco.opencv.opencv_core.Mat;
import static org.bytedeco.ffmpeg.global.avcodec.AV_CODEC_ID_MPEG4;
import static org.bytedeco.opencv.global.opencv_core.CV_8UC3;

/** Original procedural fixture. It depicts no person and contains no recorded images or audio. */
final class SyntheticVideo {
    private SyntheticVideo() {}

    static void write(Path file, int width, int height) throws IOException {
        int frames = 100;
        var image = new BufferedImage(width, height, BufferedImage.TYPE_3BYTE_BGR);
        var draw = image.createGraphics();
        try (var recorder = new FFmpegFrameRecorder(file.toFile(), width, height);
             var converter = new OpenCVFrameConverter.ToMat();
             var mat = new Mat(height, width, CV_8UC3)) {
            recorder.setVideoCodec(AV_CODEC_ID_MPEG4);
            recorder.setFrameRate(25);
            recorder.start();
            draw.scale(width / 320.0, height / 240.0);
            draw.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            var pixels = ((DataBufferByte) image.getRaster().getDataBuffer()).getData();
            for (int i = 0; i < frames; i++) {
                draw.setColor(new Color(54, 64, 77));
                draw.fillRect(0, 0, 320, 240);
                if (i % 25 < 21) {
                    drawFace(draw, i);
                }
                mat.data().put(pixels);
                recorder.record(converter.convert(mat));
            }
        } finally {
            draw.dispose();
        }
    }

    private static void drawFace(Graphics2D draw, int frame) {
        int x = frame % 3 - 1;
        draw.setPaint(new GradientPaint(95, 45, new Color(236, 201, 178), 234, 180, new Color(156, 101, 87)));
        draw.fillOval(91 + x, 27, 138, 181);
        draw.setColor(new Color(57, 40, 38));
        draw.fillArc(91 + x, 20, 138, 108, 10, 160);
        draw.setColor(new Color(115, 76, 65));
        draw.fillOval(105 + x, 84, 49, 23);
        draw.fillOval(164 + x, 84, 49, 23);
        eye(draw, 111 + x, 92);
        eye(draw, 170 + x, 92);
        draw.setPaint(new GradientPaint(153, 95, new Color(238, 194, 164), 177, 140, new Color(128, 80, 67)));
        draw.fillPolygon(new int[]{156 + x, 146 + x, 175 + x, 164 + x},
                new int[]{98, 134, 139, 99}, 4);
        draw.setColor(new Color(90, 55, 55));
        draw.fillOval(135 + x, 158, 50, frame % 11 == 0 ? 11 : 8);
        draw.setColor(new Color(210, 147, 133));
        draw.drawArc(135 + x, 157, 50, 12, 180, 180);
    }

    private static void eye(Graphics2D draw, int x, int y) {
        draw.setColor(new Color(232, 213, 201));
        draw.fillOval(x, y, 36, 12);
        draw.setColor(new Color(52, 48, 47));
        draw.fillOval(x + 13, y + 1, 11, 11);
        draw.drawArc(x, y, 36, 12, 0, 180);
    }
}
