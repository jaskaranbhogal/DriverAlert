package com.driveralert.service;

import com.driveralert.detection.DrowsinessDetector.Eyes;
import com.driveralert.detection.RollingEyeClosureTracker;
import com.driveralert.detection.YawnDetector;
import com.driveralert.model.DriverStatus;
import com.driveralert.model.EyeEventStatistics;
import com.driveralert.model.FatigueMetrics;
import com.driveralert.model.FatigueSettings;
import com.driveralert.model.MonitoringResult;
import com.driveralert.model.MouthMetrics;
import java.util.concurrent.TimeUnit;

/** Worker-owned analysis shared by live capture and recorded media. */
final class FatigueAnalysis {
    record Reading(FatigueMetrics metrics, long validEyeNanos, long closedEyeNanos, long validMouthNanos) {}

    private FatigueSettings settings;
    private RollingEyeClosureTracker eyes;
    private RollingEyeClosureTracker mouth;
    private final YawnDetector yawns;
    private int previousBlinks;
    private int previousYawns;
    private long eyeSegment;
    private long mouthSegment;
    private boolean hasTimestamp;
    private long previousTimestamp;
    private boolean previousChartEye;
    private boolean previousChartMouth;

    FatigueAnalysis(FatigueSettings settings, long maximumGapMillis) {
        this.settings = settings;
        eyes = new RollingEyeClosureTracker(settings);
        mouth = new RollingEyeClosureTracker(settings);
        yawns = new YawnDetector(settings, maximumGapMillis);
    }

    FatigueSettings settings() { return settings; }

    void configure(FatigueSettings next, long maximumGapMillis, boolean gapChanged) {
        boolean rollingChanged = next.windowMillis() != settings.windowMillis()
                || next.minimumValidMillis() != settings.minimumValidMillis()
                || next.minimumCoverage() != settings.minimumCoverage();
        boolean mouthChanged = next.mouthOpenThreshold() != settings.mouthOpenThreshold()
                || next.mouthCloseThreshold() != settings.mouthCloseThreshold()
                || next.wideMouthThreshold() != settings.wideMouthThreshold()
                || next.minimumYawnMillis() != settings.minimumYawnMillis() || gapChanged;
        settings = next;
        if (rollingChanged) {
            resetEyes();
        }
        if (rollingChanged || mouthChanged) {
            mouth = new RollingEyeClosureTracker(settings);
            mouthSegment++;
        }
        if (mouthChanged) {
            yawns.configure(settings, maximumGapMillis);
        }
    }

    void resetEyes() {
        eyes = new RollingEyeClosureTracker(settings);
        eyeSegment++;
    }

    void breakEyes() {
        eyes.breakObservation();
        eyeSegment++;
    }

    void breakMouth() {
        mouth.breakObservation();
        yawns.breakObservation();
        mouthSegment++;
    }

    Reading observe(MonitoringResult detection, Eyes classifiedEyes, EyeEventStatistics eyeEvents,
                    double mar, boolean reliable) {
        long timestamp = detection.eyeMetrics().timestampNanos();
        long maximumGap = TimeUnit.MILLISECONDS.toNanos(detection.settings().maximumObservationGapMillis());
        long delta = timestamp - previousTimestamp;
        boolean ordered = !hasTimestamp || delta > 0;
        boolean usable = reliable && ordered && detection.status() != DriverStatus.CALIBRATING;
        boolean eyeValid = usable && classifiedEyes != Eyes.UNKNOWN;
        boolean closed = classifiedEyes == Eyes.CLOSED;

        var mouthMetrics = yawns.observe(mar, timestamp, reliable && detection.status() != DriverStatus.CALIBRATING);
        boolean mouthValid = mouthMetrics.status() != MouthMetrics.Status.UNAVAILABLE;
        var eyeReading = eyes.observe(timestamp, eyeValid, closed, detection.blinkCount() > previousBlinks, maximumGap);
        var mouthReading = mouth.observe(timestamp, mouthValid, false, mouthMetrics.potentialYawns() > previousYawns,
                maximumGap);
        previousBlinks = detection.blinkCount();
        previousYawns = mouthMetrics.potentialYawns();

        boolean chartEye = eyeValid && detection.eyeMetrics().trackingValid() && Double.isFinite(eyeReading.closurePercent());
        if (previousChartEye && (!chartEye || delta > maximumGap)) {
            eyeSegment++;
        }
        if (previousChartMouth && (!mouthValid || delta > maximumGap)) {
            mouthSegment++;
        }
        previousChartEye = chartEye;
        previousChartMouth = mouthValid;
        if (ordered) {
            previousTimestamp = timestamp;
        }
        hasTimestamp = true;

        var metrics = new FatigueMetrics(settings, mouthMetrics, eyeEvents, eyeReading.closurePercent(),
                eyeReading.eventsPerMinute(), mouthReading.eventsPerMinute(), eyeReading.coverage(),
                mouthReading.coverage(), eyeSegment, mouthSegment);
        return new Reading(metrics, eyeReading.validIntervalNanos(), eyeReading.closedIntervalNanos(),
                mouthReading.validIntervalNanos());
    }
}
