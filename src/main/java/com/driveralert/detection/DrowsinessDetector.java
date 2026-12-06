package com.driveralert.detection;

import com.driveralert.model.DriverStatus;
import com.driveralert.model.EyeMetrics;
import com.driveralert.model.EyeEventStatistics;
import com.driveralert.model.MonitoringResult;
import com.driveralert.model.MonitoringSettings;
import java.util.Objects;
import java.util.concurrent.TimeUnit;

/** Stateful detector owned by one monitoring worker. Time advances only on observations. */
public final class DrowsinessDetector {
    public enum Eyes { UNKNOWN, OPEN, CLOSED }

    private MonitoringSettings settings;
    private final BlinkTracker blinks;
    private long cautionNanos;
    private long warningNanos;
    private long maximumGapNanos;
    private Eyes eyes = Eyes.UNKNOWN;
    private boolean hasTimestamp;
    private long lastTimestamp;
    private long closureStart;
    private boolean warned;
    private int warningCount;

    public DrowsinessDetector(MonitoringSettings settings) {
        blinks = new BlinkTracker(settings);
        updateSettings(settings);
    }

    public void updateSettings(MonitoringSettings settings) {
        this.settings = Objects.requireNonNull(settings);
        blinks.updateSettings(settings);
        breakObservation();
        cautionNanos = TimeUnit.MILLISECONDS.toNanos(settings.cautionMillis());
        warningNanos = TimeUnit.MILLISECONDS.toNanos(settings.warningMillis());
        maximumGapNanos = TimeUnit.MILLISECONDS.toNanos(settings.maximumObservationGapMillis());
    }

    /** Supply unavailable metrics with the capture timestamp when face or eye tracking fails. */
    public MonitoringResult observe(EyeMetrics metrics, double framesPerSecond) {
        long timestamp = metrics.timestampNanos();
        long gap = timestamp - lastTimestamp;
        if (hasTimestamp && gap <= 0) {
            clearClosure();
            eyes = Eyes.UNKNOWN;
            hasTimestamp = false;
            return unavailable(timestamp, framesPerSecond);
        }

        boolean interrupted = hasTimestamp && eyes != Eyes.UNKNOWN && gap > maximumGapNanos;
        lastTimestamp = timestamp;
        hasTimestamp = true;
        if (interrupted || !metrics.trackingValid()) {
            clearClosure();
            eyes = Eyes.UNKNOWN;
            if (metrics.trackingValid()) {
                // This valid frame may start a fresh interval after the gap.
                classify(metrics.averageEAR(), timestamp);
            }
            return unavailable(timestamp, framesPerSecond);
        }

        classify(metrics.averageEAR(), timestamp);
        if (eyes == Eyes.OPEN) {
            return result(DriverStatus.MONITORING, metrics, 0, framesPerSecond);
        }

        long elapsed = timestamp - closureStart;
        blinks.observeClosure(elapsed);
        DriverStatus status = DriverStatus.EYES_CLOSED;
        if (elapsed >= warningNanos) {
            if (!warned) {
                warningCount++;
                warned = true;
            }
            status = DriverStatus.DROWSINESS_WARNING;
        } else if (elapsed >= cautionNanos) {
            status = DriverStatus.CAUTION;
        }
        return result(status, metrics, elapsed, framesPerSecond);
    }

    private void classify(double ear, long timestamp) {
        if (eyes == Eyes.CLOSED) {
            if (ear >= settings.reopeningThreshold()) {
                blinks.reopen(timestamp - closureStart);
                clearClosure();
                eyes = Eyes.OPEN;
            }
        } else if (ear < settings.closureThreshold()) {
            blinks.beginClosure(eyes == Eyes.OPEN);
            closureStart = timestamp;
            eyes = Eyes.CLOSED;
        } else {
            eyes = Eyes.OPEN;
        }
    }

    private void clearClosure() {
        blinks.cancelClosure();
        closureStart = 0;
        warned = false;
    }

    private MonitoringResult unavailable(long timestamp, double fps) {
        return result(DriverStatus.TRACKING_LOST, EyeMetrics.unavailable(timestamp), 0, fps);
    }

    private MonitoringResult result(DriverStatus status, EyeMetrics metrics, long elapsed, double fps) {
        return new MonitoringResult(status, metrics, TimeUnit.NANOSECONDS.toMillis(elapsed), blinks.count(),
                warningCount, fps, settings);
    }

    /** Includes a valid baseline seeded on the first frame following a long gap. */
    public Eyes classifiedEyes() {
        return eyes;
    }

    public EyeEventStatistics eyeEvents() {
        return blinks.statistics();
    }

    public MonitoringResult calibrating(EyeMetrics eyes, double fps) {
        return result(DriverStatus.CALIBRATING, eyes, 0, fps);
    }

    public void breakObservation() {
        clearClosure();
        eyes = Eyes.UNKNOWN;
        hasTimestamp = false;
    }

    public void reset() {
        breakObservation();
        blinks.reset();
        warningCount = 0;
    }
}
