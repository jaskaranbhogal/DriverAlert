package com.driveralert.vision;

import com.driveralert.model.Point2D;
import com.driveralert.vision.LandmarkDetector.Landmark;
import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

/** Converts Face Mesh coordinates to the exact feature slots consumed by the legacy algorithms. */
public final class FaceMeshGeometry {
    private static final int[] TARGET = {8, 30, 36, 37, 38, 39, 40, 41, 42, 43, 44, 45, 46, 47,
            48, 54, 60, 61, 62, 63, 64, 65, 66, 67};
    private static final int[] MESH = {152, 1, 33, 160, 158, 133, 153, 144, 362, 385, 387, 263, 373, 380,
            61, 291, 78, 82, 13, 312, 308, 317, 14, 87};

    private FaceMeshGeometry() {}

    public static List<Landmark> project(FloatBuffer output, double x, double y, double width, double height,
                                         int frameWidth, int frameHeight) {
        if (output.remaining() != 1434) return List.of();
        var dense = new ArrayList<Landmark>(478);
        for (int i = 0; i < 478; i++) {
            float px = (float) (x + output.get(i * 3) * width / 256);
            float py = (float) (y + output.get(i * 3 + 1) * height / 256);
            dense.add(Float.isFinite(px) && Float.isFinite(py) && px >= 0 && py >= 0
                    && px < frameWidth && py < frameHeight ? new Landmark(px, py) : null);
        }
        return Collections.unmodifiableList(dense);
    }

    static List<Landmark> project(FloatBuffer output, FaceRegion region, int frameWidth, int frameHeight) {
        if (output.remaining() != 1434) return List.of();
        var dense = new ArrayList<Landmark>(478);
        double cos = Math.cos(region.angle());
        double sin = Math.sin(region.angle());
        for (int i = 0; i < 478; i++) {
            double u = (output.get(i * 3) / 256.0 - .5) * region.side();
            double v = (output.get(i * 3 + 1) / 256.0 - .5) * region.side();
            float x = (float) (region.x() + cos * u - sin * v);
            float y = (float) (region.y() + sin * u + cos * v);
            dense.add(x >= 0 && y >= 0 && x < frameWidth && y < frameHeight ? new Landmark(x, y) : null);
        }
        return Collections.unmodifiableList(dense);
    }

    public static List<Landmark> map(List<Landmark> dense) {
        if (dense.size() != 478) return List.of();
        var points = new ArrayList<Landmark>(Collections.nCopies(68, null));
        for (int i = 0; i < TARGET.length; i++) points.set(TARGET[i], dense.get(MESH[i]));
        return Collections.unmodifiableList(points);
    }

    public static Optional<Point2D> irisOffsets(List<Landmark> dense) {
        if (dense.size() != 478) return Optional.empty();
        var right = iris(dense, 33, 133, 159, 145, 468);
        var left = iris(dense, 362, 263, 386, 374, 473);
        if (right == null || left == null || right.distanceTo(left) > .22) return Optional.empty();
        return Optional.of(new Point2D((right.x() + left.x()) / 2, (right.y() + left.y()) / 2));
    }

    private static Point2D iris(List<Landmark> dense, int a, int b, int upper, int lower, int index) {
        var start = dense.get(a);
        var end = dense.get(b);
        var top = dense.get(upper);
        var bottom = dense.get(lower);
        var center = dense.get(index);
        if (start == null || end == null || top == null || bottom == null || center == null) return null;
        double width = distance(start, end);
        if (width < 8 || distance(top, bottom) / width < .09) return null;
        double ux = (end.x() - start.x()) / width;
        double uy = (end.y() - start.y()) / width;
        double dx = center.x() - (start.x() + end.x()) / 2;
        double dy = center.y() - (start.y() + end.y()) / 2;
        double verticalX = center.x() - (top.x() + bottom.x()) / 2;
        double verticalY = center.y() - (top.y() + bottom.y()) / 2;
        var offset = new Point2D((dx * ux + dy * uy) / width, (-verticalX * uy + verticalY * ux) / width);
        return Math.abs(offset.x()) <= .5 && Math.abs(offset.y()) <= .35 ? offset : null;
    }

    private static double distance(Landmark left, Landmark right) {
        return Math.hypot(left.x() - right.x(), left.y() - right.y());
    }
}
