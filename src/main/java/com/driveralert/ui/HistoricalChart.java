package com.driveralert.ui;

import com.driveralert.analytics.SessionRecord;
import com.driveralert.analytics.SessionSample;
import java.util.List;
import java.util.Locale;
import java.util.function.Function;
import java.util.function.ToLongFunction;
import javafx.geometry.Insets;
import javafx.scene.canvas.Canvas;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.control.ChoiceBox;
import javafx.scene.control.Label;
import javafx.scene.control.Slider;
import javafx.scene.layout.Pane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;

final class HistoricalChart extends VBox {
    private record Trace(String label, Color color, Function<SessionSample, Double> value,
                         ToLongFunction<SessionSample> segment) {}
    private enum Metric {
        SCORE("Fatigue score (points)", 0, 100, List.of(trace("Score", SessionSample::fatigueScore, SessionSample::assessmentSegment))),
        DISTRACTION("Distraction score (points)", 0, 100, List.of(trace("Distraction",
                s -> s.distraction() == null ? null : s.distraction().score(), HistoricalChart::distractionSegment))),
        PHONE("Phone confidence (%)", 0, 100, List.of(trace("Phone confidence",
                s -> s.distraction() == null || s.distraction().phoneConfidence() == null ? null
                        : 100 * s.distraction().phoneConfidence(), HistoricalChart::distractionSegment))),
        EAR("EAR (ratio)", 0, .5, List.of(trace("EAR", SessionSample::ear, SessionSample::eyeSegment))),
        MAR("MAR (ratio)", 0, 1, List.of(trace("MAR", SessionSample::mar, SessionSample::mouthSegment))),
        CLOSURE("Rolling eye closure (%)", 0, 100, List.of(trace("Rolling closure", SessionSample::closurePercent, SessionSample::eyeSegment))),
        POSE("Head pose (degrees)", -45, 45, List.of(trace("Pitch", SessionSample::pitchDegrees, SessionSample::poseSegment),
                new Trace("Yaw", Color.web("#ffd08a"), SessionSample::yawDegrees, SessionSample::poseSegment),
                new Trace("Roll", Color.web("#89e3b0"), SessionSample::rollDegrees, SessionSample::poseSegment))),
        TRACKING("Eye tracking availability", 0, 1, List.of(trace("Tracking", sample -> sample.tracking() ? 1.0 : 0.0, sample -> 0))),
        BANDS("Assessment bands", 0, 1, List.of()),
        CONTRIBUTIONS("Indicator contributions", 0, 1, List.of());

        final String label;
        final double minimum;
        final double maximum;
        final List<Trace> traces;
        Metric(String label, double minimum, double maximum, List<Trace> traces) {
            this.label = label;
            this.minimum = minimum;
            this.maximum = maximum;
            this.traces = traces;
        }
        @Override public String toString() { return label; }
    }

    private static final Color TEXT = Color.web("#b9cbdc");
    private static final Color CYAN = Color.web("#63ddf4");
    private static final double LEFT = 52;
    private static final double RIGHT = 16;
    private static final double TOP = 17;
    private static final double BOTTOM = 27;
    private final ChoiceBox<Metric> choice = new ChoiceBox<>();
    private final Canvas canvas = new Canvas();
    private final Label details = new Label();
    private final Slider cursor = new Slider();
    private final SessionRecord record;
    private final List<SessionSample> points;
    private final long span;

    HistoricalChart(SessionRecord record) {
        this.record = record;
        points = record.samples();
        span = Math.max(1, Math.max(record.durationMillis(),
                points.isEmpty() ? 0 : points.getLast().timeMillis()));
        setPadding(new Insets(12));
        setSpacing(6);
        choice.getItems().setAll(Metric.values());
        choice.setValue(Metric.SCORE);
        choice.setAccessibleText("Historical metric");
        details.setWrapText(true);
        details.getStyleClass().add("muted");
        var plot = new Pane(canvas);
        canvas.setManaged(false);
        plot.setMinSize(0, 100);
        VBox.setVgrow(plot, Priority.ALWAYS);
        canvas.widthProperty().bind(plot.widthProperty());
        canvas.heightProperty().bind(plot.heightProperty());
        canvas.widthProperty().addListener(observable -> draw());
        canvas.heightProperty().addListener(observable -> draw());
        canvas.setOnMousePressed(event -> selectTime(event.getX()));
        canvas.setOnMouseDragged(event -> selectTime(event.getX()));
        cursor.setAccessibleText("Historical sample position. Use the arrow keys to inspect values.");
        cursor.setMin(0);
        cursor.setMax(Math.max(0, points.size() - 1));
        cursor.setBlockIncrement(1);
        cursor.valueProperty().addListener(observable -> draw());
        choice.valueProperty().addListener(observable -> draw());
        getChildren().addAll(choice, plot, cursor, details);
        draw();
    }

    private static long distractionSegment(SessionSample sample) {
        return sample.distraction() == null ? 0 : sample.distraction().segment();
    }

    private static Trace trace(String label, Function<SessionSample, Double> value, ToLongFunction<SessionSample> segment) {
        return new Trace(label, Color.web("#63ddf4"), value, segment);
    }

    private void selectTime(double position) {
        if (points.isEmpty() || choice.getValue().traces.isEmpty()) {
            return;
        }
        double time = (position - LEFT) * span / Math.max(1, canvas.getWidth() - LEFT - RIGHT);
        int first = 0;
        int last = points.size() - 1;
        while (first < last) {
            int middle = (first + last) / 2;
            if (points.get(middle).timeMillis() < time) {
                first = middle + 1;
            } else {
                last = middle;
            }
        }
        if (first > 0 && Math.abs(points.get(first - 1).timeMillis() - time) <= Math.abs(points.get(first).timeMillis() - time)) {
            first--;
        }
        cursor.setValue(first);
    }

    private void draw() {
        GraphicsContext graphics = canvas.getGraphicsContext2D();
        double width = canvas.getWidth();
        double height = canvas.getHeight();
        graphics.clearRect(0, 0, width, height);
        Metric metric = choice.getValue();
        cursor.setDisable(metric.traces.isEmpty() || points.isEmpty());
        if (metric.traces.isEmpty()) {
            bars(graphics, width, height, metric);
            return;
        }
        if (points.isEmpty()) {
            details.setText("Historical samples are unavailable for this session.");
            return;
        }
        var selected = points.get((int) Math.round(cursor.getValue()));
        var readout = new StringBuilder(seconds(selected.timeMillis()));
        for (Trace trace : metric.traces) {
            Double value = trace.value().apply(selected);
            readout.append("  ·  ").append(trace.label()).append(' ')
                    .append(value == null ? "Unavailable" : String.format(Locale.ROOT, "%.3f", value));
        }
        var at = record.events().stream().filter(event -> Math.abs(event.timeMillis() - selected.timeMillis()) <= 125)
                .limit(4).map(event -> event.type().explanation()).toList();
        if (!at.isEmpty()) {
            readout.append("\nEvents within 125 ms · ").append(String.join(" · ", at));
        }
        details.setText(readout.toString());
        if (width <= LEFT + RIGHT || height <= TOP + BOTTOM) {
            return;
        }
        double graphWidth = width - LEFT - RIGHT;
        double graphHeight = height - TOP - BOTTOM;
        double minimum = metric.minimum;
        double maximum = metric.maximum;
        for (Trace trace : metric.traces) {
            for (SessionSample sample : points) {
                Double value = trace.value().apply(sample);
                if (value != null) {
                    minimum = Math.min(minimum, value);
                    maximum = Math.max(maximum, value);
                }
            }
        }
        graphics.setFill(TEXT);
        graphics.setStroke(Color.web("#2a3b4d"));
        graphics.setLineWidth(1);
        for (int step = 0; step <= 4; step++) {
            double y = TOP + step * graphHeight / 4;
            graphics.strokeLine(LEFT, y, width - RIGHT, y);
            graphics.fillText(String.format(Locale.ROOT, "%.2f", maximum - step * (maximum - minimum) / 4), 4, y + 4);
        }
        graphics.fillText("0 s", LEFT, height - 6);
        graphics.fillText(seconds(span), width - 75, height - 6);
        graphics.setStroke(Color.web("#41566a"));
        for (var event : record.events()) {
            double x = LEFT + graphWidth * event.timeMillis() / span;
            if (x <= width - RIGHT) {
                graphics.strokeLine(x, TOP, x, TOP + 5);
            }
        }
        double selectedX = LEFT + graphWidth * selected.timeMillis() / span;
        graphics.strokeLine(selectedX, TOP, selectedX, TOP + graphHeight);
        for (Trace trace : metric.traces) {
            graphics.setStroke(trace.color());
            graphics.setFill(trace.color());
            graphics.setLineWidth(1.4);
            Double previousY = null;
            double previousX = 0;
            long previousSegment = Long.MIN_VALUE;
            for (SessionSample sample : points) {
                Double value = trace.value().apply(sample);
                long segment = trace.segment().applyAsLong(sample);
                double x = LEFT + graphWidth * sample.timeMillis() / span;
                Double y = value == null ? null : TOP + (maximum - value) * graphHeight / (maximum - minimum);
                if (y != null) {
                    if (previousY != null && previousSegment == segment) {
                        if (metric == Metric.TRACKING) {
                            graphics.strokeLine(previousX, previousY, x, previousY);
                            graphics.strokeLine(x, previousY, x, y);
                        } else {
                            graphics.strokeLine(previousX, previousY, x, y);
                        }
                    } else {
                        graphics.fillOval(x - 1.5, y - 1.5, 3, 3);
                    }
                }
                previousX = x;
                previousY = y;
                previousSegment = segment;
            }
        }
        if (metric == Metric.POSE) {
            double x = LEFT + 42;
            for (Trace trace : metric.traces) {
                graphics.setFill(trace.color());
                graphics.fillText(trace.label(), x, height - 6);
                x += 43;
            }
        }
    }

    private void bars(GraphicsContext graphics, double width, double height, Metric metric) {
        var rows = new java.util.LinkedHashMap<String, Double>();
        if (metric == Metric.BANDS) {
            var levels = record.summary().assessment().levelMillis();
            for (var level : com.driveralert.model.AssessmentLevel.values()) {
                if (level != com.driveralert.model.AssessmentLevel.IDLE) {
                    rows.put(level.label(), levels.getOrDefault(level, 0L) / 1000.0);
                }
            }
            details.setText(levels.isEmpty() ? "Assessment band durations are unavailable." : "Reliable source time in each band.");
        } else {
            record.averageContributionPoints().forEach((key, value) -> rows.put(key.label(), value));
            details.setText(rows.isEmpty() ? "Contribution averages require adjacent full scores."
                    : "Time-weighted points across intervals with full scores.");
        }
        double maximum = rows.values().stream().mapToDouble(Double::doubleValue).max().orElse(1);
        double rowHeight = Math.min(28, Math.max(12, (height - 8) / Math.max(1, rows.size())));
        double y = 4;
        for (var row : rows.entrySet()) {
            graphics.setFill(TEXT);
            graphics.fillText(row.getKey(), 6, y + rowHeight * .65, 162);
            graphics.setFill(CYAN);
            double length = maximum <= 0 ? 0 : Math.max(0, width - 250) * row.getValue() / maximum;
            graphics.fillRoundRect(174, y + 3, length, rowHeight - 7, 5, 5);
            graphics.setFill(TEXT);
            graphics.fillText(String.format(Locale.ROOT, "%.2f %s", row.getValue(), metric == Metric.BANDS ? "s" : "pt"),
                    182 + length, y + rowHeight * .65);
            y += rowHeight;
        }
    }

    private static String seconds(long millis) {
        return String.format(Locale.ROOT, "%.2f s", millis / 1000.0);
    }
}
