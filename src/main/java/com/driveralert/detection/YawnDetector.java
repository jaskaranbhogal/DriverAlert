package com.driveralert.detection;

import com.driveralert.model.FatigueSettings;
import com.driveralert.model.MouthMetrics;
import com.driveralert.model.MouthMetrics.Status;
import java.util.OptionalLong;
import java.util.concurrent.TimeUnit;

/** Tracks a wide-opening candidate using verified intervals in observation time. */
public final class YawnDetector {
    private FatigueSettings settings;
    private long maximumGap;
    private long minimumDuration;
    private long allowedInterruption;
    private boolean hasTimestamp;
    private long previous;
    private boolean previousValid;
    private long lastValid;
    private double previousMar;
    private boolean opening;
    private long verifiedOpen;
    private long verifiedWide;
    private double peak;
    private int count;
    private long longest = -1;
    private long lastCompleted = -1;

    public YawnDetector(FatigueSettings settings, long maximumGapMillis) {
        configure(settings, maximumGapMillis);
    }

    public void configure(FatigueSettings settings, long maximumGapMillis) {
        this.settings = settings;
        maximumGap = TimeUnit.MILLISECONDS.toNanos(maximumGapMillis);
        minimumDuration = TimeUnit.MILLISECONDS.toNanos(settings.minimumYawnMillis());
        allowedInterruption = Math.min(maximumGap, 160_000_000);
        breakObservation();
    }

    public void breakObservation() {
        hasTimestamp = false;
        previousValid = false;
        clearOpening();
    }

    public MouthMetrics observe(double mar, long timestamp, boolean reliable) {
        long gap = timestamp - previous;
        if (!reliable || hasTimestamp && gap <= 0) {
            breakObservation();
            return metrics(Status.UNAVAILABLE, Double.NaN, 0);
        }
        if (hasTimestamp && (gap > maximumGap || !previousValid && timestamp - lastValid > allowedInterruption)) {
            clearOpening();
            previousValid = false;
        }
        previous = timestamp;
        hasTimestamp = true;

        if (!Double.isFinite(mar) || mar < 0 || mar > FatigueSettings.MAXIMUM_MAR) {
            previousValid = false;
            if (timestamp - lastValid > allowedInterruption) clearOpening();
            return metrics(Status.UNAVAILABLE, Double.NaN, 0);
        }

        boolean continuous = previousValid && gap <= maximumGap;
        boolean closed = mar <= settings.mouthCloseThreshold();
        if (opening && continuous) {
            // A reliable closing sample bounds the last opening interval. Consecutive wide samples
            // establish wide time even when the closing transition falls between video frames.
            verifiedOpen += gap;
            if (previousMar >= settings.wideMouthThreshold() && mar >= settings.wideMouthThreshold()) {
                verifiedWide += gap;
            }
        }
        if (closed) {
            if (opening && continuous) {
                lastCompleted = verifiedOpen;
                longest = Math.max(longest, verifiedOpen);
                if (qualifies()) count++;
            }
            clearOpening();
        } else if (opening || mar >= settings.mouthOpenThreshold()) {
            opening = true;
            peak = Math.max(peak, mar);
            longest = Math.max(longest, verifiedOpen);
        }

        previousValid = true;
        previousMar = mar;
        lastValid = timestamp;
        if (!opening) return metrics(Status.NORMAL, mar, 0);
        if (qualifies()) return metrics(Status.SUSTAINED_WIDE_OPENING, mar, verifiedOpen);
        if (peak >= settings.wideMouthThreshold() && verifiedWide >= minimumDuration / 3) {
            return metrics(Status.POSSIBLE_YAWN, mar, verifiedOpen);
        }
        return metrics(Status.MOUTH_OPEN, mar, verifiedOpen);
    }

    private boolean qualifies() {
        return verifiedOpen >= minimumDuration && verifiedWide >= Math.max(minimumDuration / 2, verifiedOpen / 2)
                && peak >= settings.wideMouthThreshold();
    }

    private void clearOpening() {
        opening = false;
        verifiedOpen = 0;
        verifiedWide = 0;
        peak = 0;
    }

    private MouthMetrics metrics(Status status, double mar, long duration) {
        return new MouthMetrics(status, mar, TimeUnit.NANOSECONDS.toMillis(duration), count,
                duration(lastCompleted), duration(longest));
    }

    private static OptionalLong duration(long nanos) {
        return nanos < 0 ? OptionalLong.empty() : OptionalLong.of(TimeUnit.NANOSECONDS.toMillis(nanos));
    }
}
