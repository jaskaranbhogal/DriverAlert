package com.driveralert.detection;

import com.driveralert.model.MonitoringSettings;
import java.util.concurrent.TimeUnit;

/** Counts completed episodes using classification and elapsed time supplied by the detector. */
public final class BlinkTracker {
    private long minimumNanos;
    private long maximumNanos;
    private boolean candidate;
    private int count;

    public BlinkTracker(MonitoringSettings settings) {
        updateSettings(settings);
    }

    void updateSettings(MonitoringSettings settings) {
        minimumNanos = TimeUnit.MILLISECONDS.toNanos(settings.minimumBlinkMillis());
        maximumNanos = TimeUnit.MILLISECONDS.toNanos(settings.maximumBlinkMillis());
    }

    public void beginClosure(boolean observedOpen) {
        candidate = observedOpen;
    }

    public void reopen(long closureNanos) {
        if (candidate && closureNanos >= minimumNanos && closureNanos <= maximumNanos) {
            count++;
        }
        cancelClosure();
    }

    public void cancelClosure() {
        candidate = false;
    }

    public int count() {
        return count;
    }

    public void reset() {
        cancelClosure();
        count = 0;
    }
}
