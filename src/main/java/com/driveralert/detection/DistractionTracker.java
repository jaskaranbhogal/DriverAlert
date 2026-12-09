package com.driveralert.detection;

import com.driveralert.model.*;
import com.driveralert.model.DistractionReading.PhoneState;
import com.driveralert.model.DistractionReading.State;
import com.driveralert.model.GazeReading.Direction;
import java.util.concurrent.TimeUnit;

/** Schedules no device work. All durations and event eligibility use source observations. */
public final class DistractionTracker {
    private static final long RECOVERY = 250_000_000L;
    private static final long COOLDOWN = 15_000_000_000L;
    private final GazeTracker gazeTracker = new GazeTracker();
    private final Episode gaze = new Episode();
    private final Episode down = new Episode();
    private final Episode orientation = new Episode();
    private final Episode phone = new Episode();
    private final Episode related = new Episode();
    private final Episode warning = new Episode();
    private long lastWarning;
    private boolean neutralChanged;
    private long previous;
    private boolean observed;
    private boolean priorReliable;
    private boolean priorGaze;
    private boolean priorObject;
    private Double priorScore;
    private long gazeValid;
    private long phoneValid;
    private long fullValid;
    private long firstTime;
    private double scoreTime;
    private Double maximum;
    private int phoneObservations;
    private long segment;
    private long faceNanos;
    private long faceSamples;
    private long objectNanos;
    private long objectSamples;
    private VisionStatus activeVision;
    private DistractionReading latest = DistractionReading.empty(0);
    private DistractionSettings settings = DistractionSettings.defaults();

    public record Input(Point2D iris, Double phoneConfidence, boolean objectAvailable, boolean objectFresh,
                        GazeTracker.Action calibration, VisionStatus vision) {}

    public void useNeutral(Point2D neutral) {
        neutralChanged |= gazeTracker.useNeutral(neutral);
    }

    public DistractionReading observe(Input input, HeadPoseMetrics pose, long time, boolean reliable, long maxGap,
                                       DistractionSettings configured) {
        if (!observed) firstTime = time;
        long gap = time - previous;
        boolean ordered = !observed || gap > 0;
        reliable &= ordered;
        boolean continuous = observed && priorReliable && reliable && gap <= maxGap;
        boolean boundary = neutralChanged || !settings.equals(configured) || input.calibration() != GazeTracker.Action.NONE;
        neutralChanged = false;
        boolean previouslyScored = latest.score() != null;
        if (!continuous || boundary) {
            segment++;
            gaze.unavailable();
            down.unavailable();
            orientation.unavailable();
            phone.unavailable();
            related.unavailable();
            warning.unavailable();
        }
        settings = configured;
        var head = reliable ? pose.relative().orElse(null) : null;
        var gazeReading = gazeTracker.observe(input.calibration(), reliable ? input.iris() : null, head,
                input.vision().quality(), time, maxGap, settings);
        boolean gazeAvailable = gazeReading.direction() != Direction.UNAVAILABLE;
        boolean objectAvailable = reliable && input.objectAvailable();
        boolean poseAvailable = head != null;
        boolean visible = objectAvailable && input.phoneConfidence() != null;
        boolean away = gazeAvailable && gazeReading.direction() != Direction.FORWARD;
        boolean oriented = poseAvailable && pose.orientation().nonNeutral();
        gaze.update(gazeAvailable, away, time, settings.gazeMillis(), true);
        down.update(gazeAvailable, gazeReading.direction() == Direction.DOWN, time, settings.downMillis(), true);
        orientation.update(poseAvailable, oriented, time, settings.orientationMillis(), true);
        phone.update(objectAvailable, visible, time, settings.phoneMillis(), input.objectFresh());
        boolean supported = phone.confirmed && (gaze.confirmed || down.confirmed || orientation.confirmed);
        related.update(objectAvailable && (gazeAvailable || poseAvailable), supported, time, 0, true);
        if (input.objectFresh() && visible) phoneObservations++;

        double gazePoints = gazeAvailable ? settings.gazeWeight() * Math.max(
                fraction(gaze, time, settings.gazeMillis()), fraction(down, time, settings.downMillis())) : 0;
        double orientationPoints = poseAvailable ? settings.orientationWeight()
                * fraction(orientation, time, settings.orientationMillis()) : 0;
        double phonePoints = objectAvailable && related.confirmed ? settings.phoneWeight() : 0;
        int weight = (gazeAvailable ? settings.gazeWeight() : 0) + (poseAvailable ? settings.orientationWeight() : 0)
                + (objectAvailable ? settings.phoneWeight() : 0);
        Double score = weight == 100 && reliable ? Math.min(100, gazePoints + orientationPoints + phonePoints) : null;
        boolean sustained = gaze.confirmed || down.confirmed || orientation.confirmed || related.confirmed;
        int priorWarnings = warning.count;
        warning.update(score != null, score != null && score >= settings.warningThreshold() && sustained, time,
                settings.warningMillis(), priorWarnings == 0 || time - lastWarning >= COOLDOWN);
        if (warning.count != priorWarnings) lastWarning = time;
        State state = warning.confirmed ? State.EXPERIMENTAL_WARNING
                : !gazeAvailable && !poseAvailable && !objectAvailable ? State.TRACKING_UNAVAILABLE
                : score == null ? State.INSUFFICIENT_EVIDENCE
                : sustained ? State.SUSTAINED_DEVIATION : away || oriented ? State.BRIEF_DEVIATION : State.MONITORING;
        if (previouslyScored && score == null) segment++;
        if (continuous) {
            if (gazeAvailable && priorGaze && !boundary) gazeValid += gap;
            if (objectAvailable && priorObject && !boundary) phoneValid += gap;
            if (score != null && priorScore != null && !boundary) {
                fullValid += gap;
                scoreTime += priorScore * gap;
            }
        }
        if (score != null) maximum = maximum == null ? score : Math.max(maximum, score);
        if (ordered) previous = time;
        observed = true;
        priorReliable = reliable;
        priorGaze = gazeAvailable;
        priorObject = objectAvailable;
        priorScore = score;
        activeVision = input.vision();
        if (input.vision().faceNanos() > 0) { faceNanos += input.vision().faceNanos(); faceSamples++; }
        if (input.vision().objectNanos() > 0) { objectNanos += input.vision().objectNanos(); objectSamples++; }
        PhoneState phoneState = !objectAvailable ? PhoneState.UNAVAILABLE : !visible ? PhoneState.ABSENT
                : related.confirmed ? PhoneState.POSSIBLY_RELATED : phone.confirmed ? PhoneState.SUSTAINED : PhoneState.VISIBLE;
        latest = new DistractionReading(state, gazeReading, phoneState, visible ? input.phoneConfidence() : null,
                score, gazePoints, orientationPoints, phonePoints, weight, gaze.elapsed(time), orientation.elapsed(time),
                phone.elapsed(time), ratio(gazeValid, previous - firstTime), ratio(phoneValid, previous - firstTime), gaze.count, down.count,
                orientation.count, phone.count, related.count, warning.count, warning.confirmed, time, segment);
        return latest;
    }

    public DistractionSummary finish(long spanMillis) {
        if (activeVision == null) return null;
        long span = TimeUnit.MILLISECONDS.toNanos(spanMillis);
        return new DistractionSummary(activeVision.active() == null ? null : activeVision.active().name(),
                activeVision.version(), activeVision.phoneReady() ? "YOLOX-Nano 0.1.1rc0" : null,
                latest.gaze().calibration(), nullableRatio(gazeValid, span),
                nullableRatio(phoneValid, span), nullableRatio(fullValid, span),
                fullValid > 0 ? scoreTime / fullValid : null, maximum,
                gaze.count, down.count, orientation.count, phoneObservations, phone.count, related.count, warning.count,
                faceSamples > 0 ? faceNanos / (faceSamples * 1_000_000.0) : null,
                objectSamples > 0 ? objectNanos / (objectSamples * 1_000_000.0) : null, settings);
    }

    private static double ratio(long value, long span) {
        return span > 0 ? Math.min(1, (double) value / span) : Double.NaN;
    }

    private static Double nullableRatio(long value, long span) {
        return span > 0 ? ratio(value, span) : null;
    }

    private static double fraction(Episode episode, long now, long limit) {
        return Math.min(1, episode.elapsed(now) / (double) limit);
    }

    private static final class Episode {
        private Long since;
        private Long recovering;
        private boolean confirmed;
        private boolean counted;
        private int count;

        void update(boolean valid, boolean active, long time, long requiredMillis, boolean mayConfirm) {
            if (!valid) {
                unavailable();
            } else if (!active) {
                since = null;
                confirmed = false;
                if (recovering == null) recovering = time;
                if (time - recovering >= RECOVERY) counted = false;
            } else {
                recovering = null;
                if (since == null) since = time;
                if (elapsed(time) >= requiredMillis && mayConfirm) {
                    confirmed = true;
                    if (!counted) count++;
                    counted = true;
                }
            }
        }

        long elapsed(long now) { return since == null ? 0 : TimeUnit.NANOSECONDS.toMillis(now - since); }
        void unavailable() { since = null; recovering = null; confirmed = false; }
    }
}
