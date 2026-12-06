package com.driveralert.detection;

import com.driveralert.model.FatigueSettings;
import java.util.ArrayDeque;
import java.util.concurrent.TimeUnit;

/** Tracks source-time coverage, a binary state, and events at interval endpoints. */
public final class RollingEyeClosureTracker {
    static final int MAX_INTERVALS = 16_384;

    private record Interval(long start, long end, boolean closed, boolean event) {}

    private final ArrayDeque<Interval> intervals = new ArrayDeque<>();
    private final long window;
    private final long minimumValid;
    private final double minimumCoverage;
    private boolean initialized;
    private long first;
    private long latest;
    private boolean previousValid;
    private boolean previousClosed;
    private long valid;
    private long closed;
    private int events;

    public record Reading(double closurePercent, double coverage, double eventsPerMinute,
                          long validIntervalNanos, long closedIntervalNanos) {}

    public RollingEyeClosureTracker(FatigueSettings settings) {
        window = TimeUnit.MILLISECONDS.toNanos(settings.windowMillis());
        minimumValid = TimeUnit.MILLISECONDS.toNanos(settings.minimumValidMillis());
        minimumCoverage = settings.minimumCoverage();
    }

    public Reading observe(long timestamp, boolean reliable, boolean isClosed, boolean event, long maxGapNanos) {
        if (!initialized) {
            initialized = true;
            first = timestamp;
            latest = timestamp;
            previousValid = reliable;
            previousClosed = isClosed;
            if (reliable && event) {
                add(timestamp, timestamp, false, true);
            }
            return reading(0, 0);
        }
        long duration = timestamp - latest;
        if (duration <= 0) {
            breakObservation();
            return reading(0, 0);
        }

        long observed = previousValid && reliable && duration <= maxGapNanos ? duration : 0;
        long observedClosed = previousClosed ? observed : 0;
        if (observed > 0 || reliable && event) {
            add(observed > 0 ? latest : timestamp, timestamp, previousClosed, event);
        }
        latest = timestamp;
        previousValid = reliable;
        previousClosed = isClosed;
        trim();
        return reading(observed, observedClosed);
    }

    public void breakObservation() {
        previousValid = false;
    }

    private void add(long start, long end, boolean isClosed, boolean event) {
        Interval last = intervals.peekLast();
        long duration = end - start;
        if (last != null && last.end() == start && last.closed() == isClosed && !last.event()) {
            intervals.removeLast();
            start = last.start();
        }
        intervals.addLast(new Interval(start, end, isClosed, event));
        valid += duration;
        closed += isClosed ? duration : 0;
        events += event ? 1 : 0;
    }

    private void trim() {
        while (!intervals.isEmpty()) {
            Interval firstInterval = intervals.getFirst();
            long age = latest - firstInterval.end();
            if (age >= window || intervals.size() > MAX_INTERVALS) {
                removeDuration(intervals.removeFirst(), firstInterval.end() - firstInterval.start());
                events -= firstInterval.event() ? 1 : 0;
                continue;
            }
            long excess = latest - firstInterval.start() - window;
            if (excess > 0) {
                removeDuration(intervals.removeFirst(), excess);
                intervals.addFirst(new Interval(firstInterval.start() + excess, firstInterval.end(),
                        firstInterval.closed(), firstInterval.event()));
            }
            break;
        }
    }

    private void removeDuration(Interval interval, long duration) {
        valid -= duration;
        closed -= interval.closed() ? duration : 0;
    }

    private Reading reading(long observed, long observedClosed) {
        long span = Math.min(window, latest - first);
        double coverage = span > 0 ? valid / (double) span : Double.NaN;
        boolean ready = valid >= minimumValid && coverage >= minimumCoverage;
        return new Reading(ready ? 100.0 * closed / valid : Double.NaN, coverage,
                ready ? events * 60_000_000_000.0 / valid : Double.NaN, observed, observedClosed);
    }

    int intervalCount() {
        return intervals.size();
    }
}
