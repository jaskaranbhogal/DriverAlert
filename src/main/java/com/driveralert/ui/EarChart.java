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
    private static final Color REOPEN_THRESHOLD = Color.web("#82b9ec");

    private final Canvas canvas = new Canvas();
    private record Trace(List<EarHistory.Point> points, Color color) {}

    private List<Trace> traces = List.of();
    private long now;
    private double threshold = 0.20;
    private double reopenThreshold = Double.NaN;
    private double minimumScale = 0.4;
    private boolean percent;
    private boolean signed;
    private int windowSeconds = EarHistory.WINDOW_SECONDS;

    public void setWindowSeconds(int seconds) {
        windowSeconds = Math.clamp(seconds, 1, EarHistory.WINDOW_SECONDS);
        draw();
    }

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
        update(history, now, threshold, Double.NaN, minimumScale, percent);
    }

    public void updateThresholds(EarHistory history, long now, double close, double reopen) {
        update(history, now, close, reopen, 0.4, false);
    }

    private void update(EarHistory history, long now, double threshold, double reopenThreshold,
                        double minimumScale, boolean percent) {
        this.now = now;
        this.minimumScale = minimumScale;
        this.percent = percent;
        this.threshold = threshold;
        this.reopenThreshold = reopenThreshold;
        signed = false;
        traces = List.of(new Trace(history.points(), TRACE));
        draw();
    }

    public void updatePose(EarHistory pitch, EarHistory yaw, EarHistory roll, long now) {
        this.now = now;
        threshold = Double.NaN;
        reopenThreshold = Double.NaN;
        minimumScale = 30;
        signed = true;
        percent = false;
        traces = List.of(new Trace(pitch.points(), PoseOverlay.X), new Trace(yaw.points(), PoseOverlay.Y),
                new Trace(roll.points(), PoseOverlay.Z));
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
        double bottom = height - 23;
        long windowNanos = java.util.concurrent.TimeUnit.SECONDS.toNanos(windowSeconds);
        var graphics = canvas.getGraphicsContext2D();
        graphics.clearRect(0, 0, width, height);
        graphics.setFont(Font.font("Monospaced", 10));
        graphics.setTextBaseline(VPos.CENTER);
        graphics.setFill(TEXT);
        if (traces.stream().flatMap(trace -> trace.points().stream())
                .noneMatch(point -> now - point.timestampNanos() <= windowNanos)) {
            graphics.setTextAlign(TextAlignment.CENTER);
            graphics.setFont(Font.font("System", 12));
            graphics.fillText("No signal to display", width / 2, height / 2);
            return;
        }
        double peak = traces.stream().flatMap(trace -> trace.points().stream())
                .filter(point -> now - point.timestampNanos() <= windowNanos)
                .mapToDouble(point -> Math.abs(point.ear())).max().orElse(0);
        double scale = Math.max(minimumScale, peak);
        if (Double.isFinite(threshold)) {
            scale = Math.max(scale, threshold);
        }
        if (Double.isFinite(reopenThreshold)) {
            scale = Math.max(scale, reopenThreshold);
        }
        graphics.setLineWidth(1);
        graphics.setStroke(GRID);
        graphics.setFill(TEXT);
        graphics.setTextAlign(TextAlignment.RIGHT);
        for (int step = 0; step <= 4; step++) {
            double fraction = step / 4.0;
            double y = bottom - fraction * (bottom - top);
            graphics.strokeLine(left, y, right, y);
            double tick = signed ? (2 * fraction - 1) * scale : fraction * scale;
            graphics.fillText(String.format(Locale.ROOT, signed ? "%.0f°" : percent ? "%.0f%%" : "%.2f", tick),
                    left - 7, y);
        }
        graphics.setTextAlign(TextAlignment.CENTER);
        for (int tick = 3; tick >= 0; tick--) {
            int age = tick * windowSeconds / 3;
            double x = right - (right - left) * age / windowSeconds;
            graphics.strokeLine(x, top, x, bottom);
            graphics.setTextAlign(tick == 3 ? TextAlignment.LEFT : tick == 0 ? TextAlignment.RIGHT : TextAlignment.CENTER);
            graphics.fillText(age == 0 ? "Now" : "−" + age + "s", x, bottom + 12);
        }

        drawThreshold(threshold, THRESHOLD, left, right, top, bottom, scale);
        drawThreshold(reopenThreshold, REOPEN_THRESHOLD, left, right, top, bottom, scale);

        graphics.setLineWidth(1.8);
        for (var trace : traces) {
            drawTrace(trace, left, right, top, bottom, scale, windowNanos);
        }
    }

    private void drawThreshold(double value, Color color, double left, double right,
                               double top, double bottom, double scale) {
        if (!Double.isFinite(value)) {
            return;
        }
        var graphics = canvas.getGraphicsContext2D();
        double y = bottom - (bottom - top) * (value / scale);
        graphics.setStroke(color);
        graphics.setLineDashes(5, 4);
        graphics.strokeLine(left, y, right, y);
        graphics.setLineDashes();
    }

    private void drawTrace(Trace trace, double left, double right, double top, double bottom, double scale, long windowNanos) {
        var graphics = canvas.getGraphicsContext2D();
        graphics.setStroke(trace.color());
        graphics.setFill(trace.color());
        EarHistory.Point previous = null;
        double previousX = 0;
        double previousY = 0;
        for (var point : trace.points()) {
            if (now - point.timestampNanos() > windowNanos) {
                continue;
            }
            double age = Math.clamp((now - point.timestampNanos()) / (double) windowNanos, 0, 1);
            double x = right - (right - left) * age;
            double normalized = point.ear() / scale;
            double y = bottom - (bottom - top) * (signed ? (normalized + 1) / 2 : normalized);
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
