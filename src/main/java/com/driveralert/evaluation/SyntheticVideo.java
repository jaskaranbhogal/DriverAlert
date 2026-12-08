package com.driveralert.evaluation;

import java.awt.Color;
import java.awt.AlphaComposite;
import java.awt.geom.AffineTransform;
import javax.imageio.ImageIO;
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

    static void portraitMotion(Path source, Path output) throws IOException {
        var original = ImageIO.read(source.toFile());
        if (original == null || original.getWidth() != 512 || original.getHeight() != 512) {
            throw new IOException("Expected the 512 × 512 scikit-image astronaut fixture.");
        }
        var portrait = original.getSubimage(150, 30, 150, 185);
        var image = new BufferedImage(640, 480, BufferedImage.TYPE_3BYTE_BGR);
        var draw = image.createGraphics();
        draw.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        var pixels = ((DataBufferByte) image.getRaster().getDataBuffer()).getData();
        try (var recorder = new FFmpegFrameRecorder(output.toFile(), 640, 480);
             var converter = new OpenCVFrameConverter.ToMat();
             var mat = new Mat(480, 640, CV_8UC3)) {
            recorder.setVideoCodec(AV_CODEC_ID_MPEG4);
            recorder.setVideoBitrate(4_000_000);
            recorder.setFrameRate(30);
            recorder.start();
            for (int i = 0; i < 330; i++) {
                draw.setColor(new Color(43, 48, 51));
                draw.fillRect(0, 0, 640, 480);
                if (i < 60 || i >= 210) {
                    portrait(draw, portrait, i >= 270 ? 172 : 320, 230, 1.9, 0);
                    if (i >= 270 && i < 310) portrait(draw, portrait, 468, 240, 1.65, 0);
                } else if (i < 120) {
                    double roll = Math.sin((i - 60) * Math.PI / 30) * Math.toRadians(52);
                    portrait(draw, portrait, 320, 228, 1.9, roll);
                } else if (i < 180) {
                    double movement = Math.sin((i - 120) * Math.PI / 59);
                    portrait(draw, portrait, 320 - 220 * movement, 230, 1.9 + .55 * movement, 0);
                    if (i >= 150 && i < 156) {
                        draw.setColor(new Color(43, 48, 51));
                        draw.fillRect(0, 0, 250, 480);
                    }
                }
                if (i >= 240 && i < 270) {
                    draw.setComposite(AlphaComposite.SrcOver.derive(.52f));
                    draw.setColor(Color.BLACK);
                    draw.fillRect(0, 0, 640, 480);
                    draw.setComposite(AlphaComposite.SrcOver);
                }
                mat.data().put(pixels);
                recorder.record(converter.convert(mat));
            }
        } finally {
            draw.dispose();
        }
    }

    private static void portrait(Graphics2D draw, BufferedImage portrait, double x, double y, double scale, double roll) {
        var transform = AffineTransform.getTranslateInstance(x, y);
        transform.rotate(roll);
        transform.scale(scale, scale);
        transform.translate(-portrait.getWidth() / 2.0, -portrait.getHeight() / 2.0);
        draw.drawImage(portrait, transform, null);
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
