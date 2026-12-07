package com.driveralert.detection;

import com.driveralert.model.FatigueSettings;
import com.driveralert.model.MouthMetrics;
import com.driveralert.model.MouthMetrics.Status;
import java.util.OptionalLong;
import java.util.concurrent.TimeUnit;

public final class YawnDetector {
    private FatigueSettings settings;
    private long maximumGap;
    private long minimumDuration;
    private boolean hasTimestamp;
    private long previous;
    private long started;
    private boolean opening;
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
        breakObservation();
    }

    public void breakObservation() {
        hasTimestamp = false;
        opening = false;
    }

    public MouthMetrics observe(double mar, long timestamp, boolean reliable) {
        long gap = timestamp - previous;
        if (!reliable || !Double.isFinite(mar) || mar < 0 || mar > FatigueSettings.MAXIMUM_MAR
                || hasTimestamp && gap <= 0) {
            breakObservation();
            return metrics(Status.UNAVAILABLE, Double.NaN, 0);
        }
        if (hasTimestamp && gap > maximumGap) {
            opening = false;
        }
        previous = timestamp;
        hasTimestamp = true;

        long elapsed = opening ? timestamp - started : 0;
        if (mar <= settings.mouthCloseThreshold()) {
            if (opening) {
                lastCompleted = elapsed;
                longest = Math.max(longest, elapsed);
                if (elapsed >= minimumDuration) {
                    count++;
                }
            }
            opening = false;
            return metrics(Status.NORMAL, mar, 0);
        }
        if (!opening && mar >= settings.mouthOpenThreshold()) {
            opening = true;
            started = timestamp;
        }
        if (!opening) {
            return metrics(Status.NORMAL, mar, 0);
        }
        longest = Math.max(longest, elapsed);
        return metrics(elapsed >= minimumDuration ? Status.POSSIBLE_YAWN : Status.MOUTH_OPEN,
                mar, elapsed);
    }

    private MouthMetrics metrics(Status status, double mar, long duration) {
        return new MouthMetrics(status, mar, TimeUnit.NANOSECONDS.toMillis(duration), count,
                duration(lastCompleted), duration(longest));
    }

    private static OptionalLong duration(long nanos) {
        return nanos < 0 ? OptionalLong.empty() : OptionalLong.of(TimeUnit.NANOSECONDS.toMillis(nanos));
    }
}
