import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.RenderingHints;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.imageio.ImageIO;

/** Generates the original DriverAlert app icon in multiple native ICNS sizes. */
class MacIcon {
    public static void main(String[] args) throws Exception {
        var codes = new String[]{"icp4", "icp5", "icp6", "ic07", "ic08", "ic09", "ic10"};
        var chunks = new ByteArrayOutputStream();
        try (var output = new DataOutputStream(chunks)) {
            for (int index = 0; index < codes.length; index++) {
                var png = new ByteArrayOutputStream();
                ImageIO.write(render(16 << index), "png", png);
                output.writeBytes(codes[index]);
                output.writeInt(png.size() + 8);
                png.writeTo(output);
            }
        }
        try (var output = new DataOutputStream(Files.newOutputStream(Path.of(args[0])))) {
            output.writeBytes("icns");
            output.writeInt(chunks.size() + 8);
            chunks.writeTo(output);
        }
    }

    private static BufferedImage render(int size) {
        var image = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        var graphics = image.createGraphics();
        try {
            graphics.scale(size / 128.0, size / 128.0);
            graphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            graphics.setColor(new Color(16, 28, 42));
            graphics.fillRoundRect(7, 7, 114, 114, 28, 28);
            graphics.setColor(new Color(99, 221, 244));
            graphics.setStroke(new BasicStroke(5, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            var eye = new Path2D.Double();
            eye.moveTo(24, 56);
            eye.curveTo(49, 29, 79, 29, 104, 56);
            eye.curveTo(79, 83, 49, 83, 24, 56);
            graphics.draw(eye);
            graphics.fillOval(54, 46, 20, 20);
            graphics.setColor(new Color(167, 185, 203));
            graphics.drawLine(46, 92, 35, 105);
            graphics.drawLine(82, 92, 93, 105);
            graphics.drawLine(64, 92, 64, 105);
        } finally {
            graphics.dispose();
        }
        return image;
    }
}
