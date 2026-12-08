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
    private long minimumBlinkNanos;
    private double clearClosureThreshold;
    private Eyes eyes = Eyes.UNKNOWN;
    private boolean hasTimestamp;
    private long lastTimestamp;
    private long closureStart;
    private long closingInterval;
    private boolean previouslyBothOpen;
    private boolean clearBilateralDip;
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
        minimumBlinkNanos = TimeUnit.MILLISECONDS.toNanos(settings.minimumBlinkMillis());
        clearClosureThreshold = Math.max(settings.closureThreshold() * .5,
                settings.closureThreshold() - (settings.reopeningThreshold() - settings.closureThreshold()) * .5);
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
                classify(metrics, timestamp, 0);
            }
            return interrupted ? unavailable(timestamp, framesPerSecond)
                    : result(DriverStatus.TRACKING_LOST, metrics, 0, framesPerSecond);
        }

        classify(metrics, timestamp, gap);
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

    private void classify(EyeMetrics metrics, long timestamp, long gap) {
        double ear = metrics.averageEAR();
        boolean bothOpen = Math.min(metrics.leftEAR(), metrics.rightEAR()) >= settings.reopeningThreshold();
        boolean bothClearlyClosed = Math.max(metrics.leftEAR(), metrics.rightEAR()) <= clearClosureThreshold;
        if (eyes == Eyes.CLOSED) {
            if (ear >= settings.reopeningThreshold()) {
                long elapsed = timestamp - closureStart;
                // A short sampled dip may straddle both frame boundaries. Require convincing bilateral
                // evidence and nearby open samples, and use the midpoints as the event duration estimate.
                boolean sampledShortBlink = elapsed < minimumBlinkNanos && closingInterval > 0
                        && closingInterval <= minimumBlinkNanos && gap <= minimumBlinkNanos
                        && closingInterval >= minimumBlinkNanos - elapsed && clearBilateralDip && bothOpen;
                long blinkDuration = sampledShortBlink ? elapsed - gap / 2 + closingInterval / 2 : elapsed;
                blinks.reopen(elapsed, blinkDuration, sampledShortBlink);
                clearClosure();
                eyes = Eyes.OPEN;
            } else if (closingInterval > 0 && bothClearlyClosed) {
                clearBilateralDip = true;
            }
        } else if (ear < settings.closureThreshold()) {
            blinks.beginClosure(eyes == Eyes.OPEN);
            closureStart = timestamp;
            closingInterval = eyes == Eyes.OPEN && previouslyBothOpen ? gap : 0;
            clearBilateralDip = bothClearlyClosed;
            eyes = Eyes.CLOSED;
        } else {
            eyes = Eyes.OPEN;
        }
        previouslyBothOpen = eyes == Eyes.OPEN && bothOpen;
    }

    private void clearClosure() {
        blinks.cancelClosure();
        closureStart = 0;
        closingInterval = 0;
        clearBilateralDip = false;
        previouslyBothOpen = false;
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
