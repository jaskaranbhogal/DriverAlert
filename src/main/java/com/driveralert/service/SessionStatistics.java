package com.driveralert.service;

import com.driveralert.capture.InputSource;
import com.driveralert.model.DetectionProfile;
import com.driveralert.model.DriverStatus;
import com.driveralert.model.EyeMetrics;
import com.driveralert.model.MonitoringResult;
import com.driveralert.model.SessionSummary;
import java.util.OptionalLong;
import java.util.concurrent.TimeUnit;

final class SessionStatistics {
    private final InputSource.Type source;
    private final long started;
    private DetectionProfile profile;
    private EyeMetrics previous;
    private DriverStatus previousStatus = DriverStatus.IDLE;
    private long validNanos;
    private long firstMedia;
    private long lastMedia;
    private long firstPublished;
    private long lastPublished;
    private long frames;
    private long longest;
    private boolean anyDetection;
    private int cautions;
    private int blinks;
    private int warnings;
    private boolean thresholdsChanged;
    private boolean estimatedMediaTiming;
    private boolean previousReliable;
    private boolean timedInterval;

    SessionStatistics(InputSource.Type source, long started, DetectionProfile profile) {
        this.source = source;
        this.started = started;
        this.profile = profile;
    }

    void observe(EyeMetrics eyes, MonitoringResult result, long published,
                 DetectionProfile activeProfile, boolean reliableTiming) {
        estimatedMediaTiming |= !reliableTiming;
        long timestamp = eyes.timestampNanos();
        if (frames++ == 0) {
            firstMedia = timestamp;
            firstPublished = published;
        }
        lastMedia = timestamp;
        lastPublished = published;
        if (previous != null && previousReliable && reliableTiming) {
            long interval = timestamp - previous.timestampNanos();
            timedInterval |= interval > 0;
            if (interval > 0 && interval <= TimeUnit.MILLISECONDS.toNanos(result.settings().maximumObservationGapMillis())
                    && previous.trackingValid() && eyes.trackingValid()) {
                validNanos += interval;
            }
        }
        previous = eyes;
        previousReliable = reliableTiming;
        if (result.status() == DriverStatus.CAUTION && previousStatus != DriverStatus.CAUTION) {
            cautions++;
        }
        if (result.status() != DriverStatus.CALIBRATING && result.eyeMetrics().trackingValid()) {
            anyDetection = true;
            longest = Math.max(longest, result.eyeClosureMillis());
        }
        previousStatus = result.status();
        blinks = result.blinkCount();
        warnings = result.warningCount();
        if (!profile.equals(activeProfile)) {
            thresholdsChanged |= !profile.effective().equals(activeProfile.effective());
            profile = activeProfile;
        }
    }

    SessionSummary finish(long ended) {
        long wall = Math.max(0, ended - started);
        boolean video = source == InputSource.Type.VIDEO;
        long span = video ? Math.max(0, lastMedia - firstMedia) : wall;
        long valid = Math.min(span, validNanos);
        double fps = frames > 1 && lastPublished - firstPublished > 0
                ? (frames - 1) * 1_000_000_000.0 / (lastPublished - firstPublished) : Double.NaN;
        boolean coverageAvailable = span > 0 && (video ? timedInterval : frames > 0);
        return new SessionSummary(source, millis(wall), video && frames > 1 ? measured(span) : OptionalLong.empty(),
                blinks, cautions, warnings, anyDetection ? OptionalLong.of(longest) : OptionalLong.empty(), fps,
                coverageAvailable ? measured(valid) : OptionalLong.empty(),
                coverageAvailable ? measured(span - valid) : OptionalLong.empty(),
                coverageAvailable ? valid / (double) span : Double.NaN, profile, thresholdsChanged, estimatedMediaTiming);
    }

    private static OptionalLong measured(long nanos) {
        return OptionalLong.of(millis(nanos));
    }

    private static long millis(long nanos) {
        return TimeUnit.NANOSECONDS.toMillis(nanos);
    }
}
