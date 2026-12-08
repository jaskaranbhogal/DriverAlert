package com.driveralert.vision;

import com.driveralert.vision.LandmarkDetector.Landmark;
import java.util.List;

/** Square region in source pixels. Angle is the clockwise rotation of its horizontal axis. */
public record FaceRegion(double x, double y, double side, double angle) {
    double sourceX(double u, double v) {
        return x + Math.cos(angle) * u - Math.sin(angle) * v;
    }

    double sourceY(double u, double v) {
        return y + Math.sin(angle) * u + Math.cos(angle) * v;
    }

    static FaceRegion fromMesh(List<Landmark> points) {
        if (points.size() != 478) return null;
        var top = points.get(10);
        var chin = points.get(152);
        var nose = points.get(1);
        var left = points.get(234);
        var right = points.get(454);
        if (top == null || chin == null || nose == null) return null;
        double dx = chin.x() - top.x();
        double dy = chin.y() - top.y();
        double height = Math.hypot(dx, dy);
        double width = left == null || right == null ? 0 : Math.hypot(right.x() - left.x(), right.y() - left.y());
        double x = (top.x() + chin.x()) / 2.0;
        double y = (top.y() + chin.y()) / 2.0;
        if (left != null && right != null) {
            x = .7 * x + .15 * (left.x() + right.x());
            y = .7 * y + .15 * (left.y() + right.y());
        }
        double span = Math.max(height, width);
        if (span < 32 || height < .45 * span || Math.hypot(nose.x() - x, nose.y() - y) > .5 * span) return null;
        return new FaceRegion(x, y, span * 1.55, Math.atan2(-dx, dy));
    }

    boolean agrees(FaceRegion other) {
        double scale = Math.max(side, other.side);
        return Math.min(side, other.side) >= .5 * scale && Math.hypot(x - other.x, y - other.y) <= .35 * scale;
    }

    FaceRegion blend(FaceRegion other, double weight) {
        double delta = Math.IEEEremainder(other.angle - angle, 2 * Math.PI);
        return new FaceRegion(x + weight * (other.x - x), y + weight * (other.y - y),
                side + weight * (other.side - side), angle + weight * delta);
    }
}
