package com.driveralert.ui;

import com.driveralert.model.EyeMetrics;
import java.util.ArrayDeque;
import java.util.List;
import java.util.concurrent.TimeUnit;

/** A rolling series of timestamped EAR samples, with explicit breaks in the trace. */
public final class EarHistory {
    public static final int WINDOW_SECONDS = 45;
    static final long WINDOW_NANOS = TimeUnit.SECONDS.toNanos(WINDOW_SECONDS);
    static final long SAMPLE_INTERVAL_NANOS = TimeUnit.MILLISECONDS.toNanos(100);
    static final int MAX_SAMPLES = (int) (WINDOW_NANOS / SAMPLE_INTERVAL_NANOS) + 1;

    public record Point(long timestampNanos, double ear, boolean startsSegment) {}

    private final ArrayDeque<Point> points = new ArrayDeque<>();
    private Long lastObservation;
    private boolean gap = true;

    public void observe(EyeMetrics eyes, long maximumGapMillis) {
        observe(eyes.timestampNanos(), eyes.trackingValid() ? eyes.averageEAR() : Double.NaN, maximumGapMillis);
    }

    public void breakTrace() {
        gap = true;
    }

    public void observe(long timestamp, double value, long maximumGapMillis) {
        boolean valid = Double.isFinite(value);
        if (!valid) {
            gap = true;
        }
        if (lastObservation != null && timestamp - lastObservation <= 0) {
            return;
        }
        if (lastObservation != null
                && timestamp - lastObservation > TimeUnit.MILLISECONDS.toNanos(maximumGapMillis)) {
            gap = true;
        }
        lastObservation = timestamp;
        if (!valid) {
            return;
        }

        Point last = points.peekLast();
        if (last != null && timestamp - last.timestampNanos() < SAMPLE_INTERVAL_NANOS) {
            return;
        }
        points.addLast(new Point(timestamp, value, gap || last == null));
        gap = false;
        expire(timestamp);
        while (points.size() > MAX_SAMPLES) {
            points.removeFirst();
        }
    }

    public void expire(long now) {
        while (!points.isEmpty() && now - points.getFirst().timestampNanos() > WINDOW_NANOS) {
            points.removeFirst();
        }
    }

    public List<Point> points() {
        return List.copyOf(points);
    }

    public void clear() {
        points.clear();
        lastObservation = null;
        gap = true;
    }
}
