package com.driveralert.assessment;

import java.util.ArrayDeque;

final class EvidenceWindow {
    static final int MAX_INTERVALS = 16_384;
    static final int EYES = 1;
    static final int CLOSED = 2;
    static final int MOUTH = 4;
    static final int POSE = 8;

    record Events(int blinks, long blinkMillis, int extended, int yawns, int nods) {
        static final Events NONE = new Events(0, 0, 0, 0, 0);
    }

    private record Interval(long start, long end, int channels, Events events) {}

    private final ArrayDeque<Interval> intervals = new ArrayDeque<>();
    private final long windowNanos;
    private final long started;
    private long eyes;
    private long closed;
    private long mouth;
    private long pose;
    private int blinks;
    private long blinkMillis;
    private int extended;
    private int yawns;
    private int nods;
    private long elapsed;

    EvidenceWindow(long started, long windowNanos) {
        this.started = started;
        this.windowNanos = windowNanos;
    }

    void advance(long time, long gap, int channels, Events events) {
        if (channels != 0 || !events.equals(Events.NONE)) {
            long start = channels == 0 ? time : time - gap;
            var last = intervals.peekLast();
            var addition = new Interval(start, time, channels, events);
            credit(addition, time - start);
            count(events, 1);
            if (last != null && last.end() == start && last.channels() == channels && last.events().equals(Events.NONE)) {
                intervals.removeLast();
                addition = new Interval(last.start(), time, channels, events);
            }
            intervals.addLast(addition);
        }
        elapsed = time - started;
        while (!intervals.isEmpty()) {
            var first = intervals.getFirst();
            if (time - first.end() >= windowNanos || intervals.size() > MAX_INTERVALS) {
                intervals.removeFirst();
                credit(first, first.start() - first.end());
                count(first.events(), -1);
                continue;
            }
            long excess = time - first.start() - windowNanos;
            if (excess > 0) {
                intervals.removeFirst();
                credit(first, -excess);
                intervals.addFirst(new Interval(first.start() + excess, first.end(), first.channels(), first.events()));
            }
            break;
        }
    }

    private void credit(Interval interval, long duration) {
        int channels = interval.channels();
        if ((channels & EYES) != 0) eyes += duration;
        if ((channels & CLOSED) != 0) closed += duration;
        if ((channels & MOUTH) != 0) mouth += duration;
        if ((channels & POSE) != 0) pose += duration;
    }

    private void count(Events events, int direction) {
        blinks += direction * events.blinks();
        blinkMillis += direction * events.blinkMillis();
        extended += direction * events.extended();
        yawns += direction * events.yawns();
        nods += direction * events.nods();
    }

    double coverage(long valid) { return elapsed > 0 ? valid / (double) Math.min(windowNanos, elapsed) : Double.NaN; }
    static double rate(int count, long valid) { return valid > 0 ? count * 60_000_000_000.0 / valid : Double.NaN; }
    long elapsed() { return elapsed; }
    long eyes() { return eyes; }
    long closed() { return closed; }
    long mouth() { return mouth; }
    long pose() { return pose; }
    int blinks() { return blinks; }
    int extended() { return extended; }
    int yawns() { return yawns; }
    int nods() { return nods; }
    double meanBlinkMillis() { return blinks > 0 ? blinkMillis / (double) blinks : Double.NaN; }
    int intervalCount() { return intervals.size(); }
}
