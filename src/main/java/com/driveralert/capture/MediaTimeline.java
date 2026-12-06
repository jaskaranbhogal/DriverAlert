package com.driveralert.capture;

import java.io.IOException;
import java.util.concurrent.TimeUnit;

/** Normalizes stream PTS and supplies a display-only fallback for missing or unordered timestamps. */
final class MediaTimeline {
    record Position(long nanos, boolean reliable) {}

    private static final long MAX_TIMESTAMP_MICROS = TimeUnit.NANOSECONDS.toMicros(Long.MAX_VALUE) / 2;
    private final long nominalStep;
    private Long previousPts;
    private boolean started;
    private long previousPtsPosition;
    private long position;

    MediaTimeline(double fps) {
        nominalStep = Double.isFinite(fps) && fps >= 1 && fps <= 240
                ? Math.round(1_000_000_000.0 / fps) : 0;
    }

    Position advance(long timestampMicros) throws IOException {
        boolean available = timestampMicros >= -MAX_TIMESTAMP_MICROS && timestampMicros <= MAX_TIMESTAMP_MICROS;
        boolean ordered = available && (previousPts == null || timestampMicros > previousPts);
        boolean reliable = ordered && !started;
        if (started) {
            if (ordered && previousPts != null) {
                try {
                    long actual = Math.addExact(previousPtsPosition, Math.multiplyExact(timestampMicros - previousPts, 1_000));
                    if (actual > position) {
                        position = actual;
                        reliable = true;
                    }
                } catch (ArithmeticException e) {
                    throw new IOException("Video timestamps exceed the supported range.", e);
                }
            }
            if (!reliable) {
                if (nominalStep == 0 || position > Long.MAX_VALUE - nominalStep) {
                    throw new IOException("Video has no usable timestamps or nominal frame rate.");
                }
                position += nominalStep;
            }
        }
        // Rebase a regressing clock after marking the frame unreliable. Duplicates keep the old anchor.
        if (available && (previousPts == null || timestampMicros != previousPts)) {
            previousPts = timestampMicros;
            previousPtsPosition = position;
        }
        started = true;
        return new Position(position, reliable);
    }
}
