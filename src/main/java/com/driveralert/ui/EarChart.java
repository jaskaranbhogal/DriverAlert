package com.driveralert.ui;

import java.util.List;
import java.util.Locale;
import javafx.geometry.VPos;
import javafx.scene.canvas.Canvas;
import javafx.scene.layout.Region;
import javafx.scene.paint.Color;
import javafx.scene.text.Font;
import javafx.scene.text.TextAlignment;

/** Draws a small, bounded trace without a JavaFX node for each sample. */
public final class EarChart extends Region {
    private static final Color GRID = Color.web("#263746");
    private static final Color TEXT = Color.web("#a7b9cb");
    private static final Color TRACE = Color.web("#63ddf4");
    private static final Color THRESHOLD = Color.web("#efb96b");

    private final Canvas canvas = new Canvas();
    private List<EarHistory.Point> points = List.of();
    private long now;
    private double threshold = 0.20;
    private double minimumScale = 0.4;
    private boolean percent;

    public EarChart() {
        setMinSize(230, 126);
        setPrefSize(410, 200);
        getChildren().add(canvas);
        setAccessibleText("Average eye aspect ratio over the last 45 seconds, with closure threshold");
    }

    public void update(EarHistory history, long now, double threshold) {
        update(history, now, threshold, 0.4, false);
    }

    public void update(EarHistory history, long now, double threshold, double minimumScale, boolean percent) {
        this.now = now;
        this.minimumScale = minimumScale;
        this.percent = percent;
        this.threshold = threshold;
        points = history.points();
        draw();
    }

    @Override
    protected void layoutChildren() {
        canvas.setWidth(getWidth());
        canvas.setHeight(getHeight());
        draw();
    }

    private void draw() {
        double width = canvas.getWidth();
        double height = canvas.getHeight();
        if (width < 100 || height < 95) {
            return;
        }
        double left = 45;
        double right = width - 14;
        double top = 12;
        double bottom = height - 39;
        double peak = points.stream().mapToDouble(EarHistory.Point::ear).max().orElse(0);
        double scale = Math.max(minimumScale, Math.max(peak, Double.isFinite(threshold) ? threshold : 0));
        var graphics = canvas.getGraphicsContext2D();
        graphics.clearRect(0, 0, width, height);
        graphics.setFont(Font.font("System", 11));
        graphics.setTextBaseline(VPos.CENTER);
        graphics.setLineWidth(1);
        graphics.setStroke(GRID);
        graphics.setFill(TEXT);
        graphics.setTextAlign(TextAlignment.RIGHT);
        for (int step = 0; step <= 4; step++) {
            double fraction = step / 4.0;
            double y = bottom - fraction * (bottom - top);
            graphics.strokeLine(left, y, right, y);
            graphics.fillText(String.format(Locale.ROOT, percent ? "%.0f%%" : "%.2f", fraction * scale), left - 7, y);
        }
        graphics.setTextAlign(TextAlignment.CENTER);
        for (int age = EarHistory.WINDOW_SECONDS; age >= 0; age -= 15) {
            double x = right - (right - left) * age / EarHistory.WINDOW_SECONDS;
            graphics.strokeLine(x, top, x, bottom);
            graphics.fillText(age == 0 ? "Now" : "−" + age + "s", x, bottom + 12);
        }
        graphics.fillText("Time relative to now", (left + right) / 2, height - 7);

        if (Double.isFinite(threshold)) {
            double thresholdY = bottom - (bottom - top) * (threshold / scale);
            graphics.setStroke(THRESHOLD);
            graphics.setLineDashes(5, 4);
            graphics.strokeLine(left, thresholdY, right, thresholdY);
            graphics.setLineDashes();
        }

        graphics.setStroke(TRACE);
        graphics.setFill(TRACE);
        graphics.setLineWidth(1.8);
        EarHistory.Point previous = null;
        double previousX = 0;
        double previousY = 0;
        for (var point : points) {
            double age = Math.clamp((now - point.timestampNanos()) / (double) EarHistory.WINDOW_NANOS, 0, 1);
            double x = right - (right - left) * age;
            double y = bottom - (bottom - top) * (point.ear() / scale);
            if (point.startsSegment() || previous == null) {
                graphics.fillOval(x - 1.5, y - 1.5, 3, 3);
            } else {
                graphics.strokeLine(previousX, previousY, x, y);
            }
            previous = point;
            previousX = x;
            previousY = y;
        }
    }
}
