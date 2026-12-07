package com.driveralert.detection;

import com.driveralert.model.MonitoringSettings;
import com.driveralert.model.EyeEventStatistics;
import java.util.OptionalLong;
import java.util.concurrent.TimeUnit;

/** Counts completed episodes using classification and elapsed time supplied by the detector. */
public final class BlinkTracker {
    private long minimumNanos;
    private long maximumNanos;
    private boolean candidate;
    private int count;
    private boolean extended;
    private int extendedCount;
    private int completedClosures;
    private double totalBlinkNanos;
    private double totalClosureNanos;
    private long longestBlinkNanos = -1;
    private long lastBlinkNanos = -1;
    private long longestClosureNanos = -1;
    private long lastClosureNanos = -1;

    public BlinkTracker(MonitoringSettings settings) {
        updateSettings(settings);
    }

    void updateSettings(MonitoringSettings settings) {
        minimumNanos = TimeUnit.MILLISECONDS.toNanos(settings.minimumBlinkMillis());
        maximumNanos = TimeUnit.MILLISECONDS.toNanos(settings.maximumBlinkMillis());
    }

    public void beginClosure(boolean observedOpen) {
        candidate = observedOpen;
        extended = false;
        longestClosureNanos = Math.max(0, longestClosureNanos);
    }

    public void reopen(long closureNanos) {
        reopen(closureNanos, closureNanos, false);
    }

    void reopen(long closureNanos, long blinkNanos, boolean sampledShortBlink) {
        observeClosure(closureNanos);
        completedClosures++;
        lastClosureNanos = closureNanos;
        totalClosureNanos += closureNanos;
        if (candidate && closureNanos <= maximumNanos && blinkNanos <= maximumNanos
                && (closureNanos >= minimumNanos || sampledShortBlink)) {
            count++;
            totalBlinkNanos += blinkNanos;
            lastBlinkNanos = blinkNanos;
            longestBlinkNanos = Math.max(longestBlinkNanos, blinkNanos);
        }
        cancelClosure();
    }

    void observeClosure(long closureNanos) {
        longestClosureNanos = Math.max(longestClosureNanos, closureNanos);
        if (closureNanos > maximumNanos && !extended) {
            extended = true;
            extendedCount++;
        }
    }

    public EyeEventStatistics statistics() {
        return new EyeEventStatistics(average(totalBlinkNanos, count), duration(longestBlinkNanos),
                extendedCount, average(totalClosureNanos, completedClosures), duration(longestClosureNanos),
                duration(lastBlinkNanos));
    }

    private static OptionalLong average(double nanos, int count) {
        return count == 0 ? OptionalLong.empty() : duration((long) (nanos / count));
    }

    private static OptionalLong duration(long nanos) {
        return nanos < 0 ? OptionalLong.empty() : OptionalLong.of(TimeUnit.NANOSECONDS.toMillis(nanos));
    }

    public void cancelClosure() {
        candidate = false;
        extended = false;
    }

    public int count() {
        return count;
    }

    public void reset() {
        cancelClosure();
        count = 0;
        extendedCount = 0;
        completedClosures = 0;
        totalBlinkNanos = 0;
        totalClosureNanos = 0;
        longestBlinkNanos = -1;
        lastBlinkNanos = -1;
        longestClosureNanos = -1;
        lastClosureNanos = -1;
    }
}
