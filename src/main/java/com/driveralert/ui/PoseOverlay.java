package com.driveralert.ui;

import com.driveralert.model.HeadPoseEstimate.Axes;
import com.driveralert.model.Point2D;
import javafx.scene.image.ImageView;
import javafx.scene.layout.Pane;
import javafx.scene.paint.Color;
import javafx.scene.shape.Line;
import javafx.scene.shape.Rectangle;

public final class PoseOverlay extends Pane {
    public static final Color X = Color.web("#ff8391");
    public static final Color Y = Color.web("#84e9a4");
    public static final Color Z = Color.web("#72baff");

    private final Line x = line(X);
    private final Line y = line(Y);
    private final Line z = line(Z);
    private final Rectangle clip = new Rectangle();
    private ImageView preview;
    private Axes axes;

    public PoseOverlay() {
        setManaged(false);
        setMouseTransparent(true);
        setVisible(false);
        setClip(clip);
        getChildren().addAll(x, y, z);
    }

    public void attach(ImageView preview) {
        this.preview = preview;
        preview.boundsInParentProperty().addListener((ignored, before, after) -> redraw());
    }

    public void update(Axes axes) {
        this.axes = axes;
        redraw();
    }

    private void redraw() {
        var image = preview.getImage();
        setVisible(axes != null && image != null);
        if (!isVisible()) {
            return;
        }
        var bounds = preview.getBoundsInParent();
        clip.setX(bounds.getMinX());
        clip.setY(bounds.getMinY());
        clip.setWidth(bounds.getWidth());
        clip.setHeight(bounds.getHeight());
        double sx = bounds.getWidth() / image.getWidth();
        double sy = bounds.getHeight() / image.getHeight();
        double left = bounds.getMinX();
        double top = bounds.getMinY();
        // Use the image transform, including a horizontal flip if a mirrored preview is enabled.
        if (preview.getScaleX() < 0) {
            left = bounds.getMaxX();
            sx = -sx;
        }
        draw(x, axes.origin(), axes.x(), left, top, sx, sy);
        draw(y, axes.origin(), axes.y(), left, top, sx, sy);
        draw(z, axes.origin(), axes.z(), left, top, sx, sy);
    }

    private static void draw(Line line, Point2D origin, Point2D end, double x, double y, double sx, double sy) {
        line.setStartX(x + sx * origin.x());
        line.setStartY(y + sy * origin.y());
        line.setEndX(x + sx * end.x());
        line.setEndY(y + sy * end.y());
    }

    private static Line line(Color color) {
        var line = new Line();
        line.setStroke(color);
        line.setStrokeWidth(2.5);
        return line;
    }
}
