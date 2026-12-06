package com.driveralert.analytics;

import com.driveralert.analytics.SessionEvent.State;
import com.driveralert.analytics.SessionEvent.Type;
import com.driveralert.analytics.SessionRecord.Configuration;
import com.driveralert.capture.InputSource;
import com.driveralert.detection.CalibrationService;
import com.driveralert.model.AssessmentEvidence.Indicator;
import com.driveralert.model.AssessmentLevel;
import com.driveralert.model.DriverStatus;
import com.driveralert.model.EyeMetrics;
import com.driveralert.model.FatigueAssessment;
import com.driveralert.model.HeadPoseMetrics;
import com.driveralert.model.MonitoringResult;
import com.driveralert.model.MouthMetrics.Status;
import com.driveralert.model.PoseCalibrationResult;
import com.driveralert.model.SessionSummary;
import com.driveralert.util.AppVersion;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.OptionalLong;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

/** Worker-owned collection independent of dashboard refresh and chart rendering. */
public final class SessionTimeline {
    private record Point(SessionSample sample, boolean priority) {}

    private final UUID id = UUID.randomUUID();
    private final String startedAt = Instant.now().toString();
    private final InputSource.Type source;
    private final long origin;
    private final Configuration initial;
    private final ArrayList<SessionEvent> events = new ArrayList<>();
    private final ArrayList<Point> samples = new ArrayList<>();
    private final EnumMap<Indicator, Double> pointMillis = new EnumMap<>(Indicator.class);
    private Configuration configuration;
    private MonitoringResult previous;
    private FatigueAssessment previousAssessment;
    private HeadPoseMetrics previousPose;
    private CalibrationService.State earCalibration = CalibrationService.State.IDLE;
    private long previousTime;
    private Boolean tracked;
    private int extendedIndex = -1;
    private int yawnIndex = -1;
    private long omittedEvents;
    private long omittedPrioritySamples;
    private long interval = 250;
    private long lastRegular = -interval;
    private long contributionMillis;
    private int regularCount;
    private SessionSample lastSample;

    public SessionTimeline(InputSource.Type source, long origin, Configuration initial) {
        this.source = source;
        this.origin = origin;
        this.initial = initial;
        configuration = initial;
    }

    public void observe(EyeMetrics rawEyes, MonitoringResult reading, CalibrationService.Progress calibration,
                        HeadPoseMetrics pose, FatigueAssessment assessment, Configuration applied) {
        long nanos = rawEyes.timestampNanos();
        long time = Math.max(previousTime, millis(source == InputSource.Type.VIDEO ? nanos : nanos - origin));
        boolean settingsChanged = !configuration.equals(applied);
        boolean hadEvents = false;

        if (settingsChanged) {
            add(Type.SETTINGS_CHANGED, time, null, State.TRANSITION, Map.of(), "", applied);
            configuration = applied;
            hadEvents = true;
        }
        boolean tracking = rawEyes.trackingValid() && reading.status() != DriverStatus.TRACKING_LOST;
        if (tracked != null && tracked != tracking) {
            add(tracking ? Type.TRACKING_RECOVERED : Type.TRACKING_LOST, time, null, State.TRANSITION, Map.of(), "", null);
            hadEvents = true;
        }
        tracked = tracking;
        var fatigue = reading.fatigue();
        var oldFatigue = previous == null ? null : previous.fatigue();
        boolean closed = reading.status() == DriverStatus.EYES_CLOSED || reading.status() == DriverStatus.CAUTION
                || reading.status() == DriverStatus.DROWSINESS_WARNING;
        if (extendedIndex >= 0 && (!closed || settingsChanged || reading.eyeClosureMillis() < previous.eyeClosureMillis())) {
            boolean reopened = !settingsChanged && reading.status() == DriverStatus.MONITORING;
            long duration = reopened ? fatigue.eyeEvents().lastCompletedClosureMillis().orElse(previous.eyeClosureMillis())
                    : previous.eyeClosureMillis();
            closeExtended(reopened ? State.COMPLETED : State.INTERRUPTED, duration);
        }
        if (reading.blinkCount() > (previous == null ? 0 : previous.blinkCount())) {
            add(Type.BLINK, time, value(fatigue.eyeEvents().lastCompletedBlinkMillis()), State.COMPLETED, Map.of(), "", null);
            hadEvents = true;
        }
        if (fatigue.eyeEvents().extendedClosures() > (oldFatigue == null ? 0 : oldFatigue.eyeEvents().extendedClosures())) {
            int index = events.size();
            long duration = closed ? reading.eyeClosureMillis()
                    : fatigue.eyeEvents().lastCompletedClosureMillis().orElse(0);
            add(Type.EXTENDED_CLOSURE, time, duration, closed ? State.CONFIRMED : State.COMPLETED, ear(reading), "", null);
            extendedIndex = closed && index < events.size() ? index : -1;
            hadEvents = true;
        }
        if (reading.status() == DriverStatus.CAUTION && (previous == null || previous.status() != DriverStatus.CAUTION)) {
            add(Type.EAR_CAUTION, time, reading.eyeClosureMillis(), State.CONFIRMED, ear(reading), "", null);
            hadEvents = true;
        }
        if (reading.warningCount() > (previous == null ? 0 : previous.warningCount())) {
            add(Type.EAR_WARNING, time, reading.eyeClosureMillis(), State.CONFIRMED, ear(reading), "", null);
            hadEvents = true;
        }
        var mouth = fatigue.mouth();
        if (yawnIndex >= 0 && (mouth.status() != Status.POSSIBLE_YAWN
                || fatigue.mouthSegment() != oldFatigue.mouthSegment())) {
            boolean ended = fatigue.mouthSegment() == oldFatigue.mouthSegment()
                    && mouth.status() == Status.NORMAL;
            finishEvent(yawnIndex, ended ? State.COMPLETED : State.INTERRUPTED,
                    ended ? mouth.lastCompletedOpeningMillis().orElse(oldFatigue.mouth().openingMillis())
                            : oldFatigue.mouth().openingMillis());
            yawnIndex = -1;
        }
        if (mouth.potentialYawns() > (oldFatigue == null ? 0 : oldFatigue.mouth().potentialYawns())) {
            int index = events.size();
            add(Type.YAWN, time, mouth.openingMillis(), State.CONFIRMED, Map.of("mar", mouth.mar()), "", null);
            yawnIndex = index < events.size() ? index : -1;
            hadEvents = true;
        }
        if (pose.potentialNods() > (previousPose == null ? 0 : previousPose.potentialNods())) {
            var nod = pose.lastNod().orElseThrow();
            add(Type.HEAD_NOD, time, nod.durationMillis(), State.COMPLETED,
                    Map.of("peakPitchDegrees", nod.peakPitchDegrees()), "", null);
            hadEvents = true;
        }
        if (pose.sustainedEvents() > (previousPose == null ? 0 : previousPose.sustainedEvents())) {
            var angles = pose.relative().orElseThrow();
            add(Type.SUSTAINED_ORIENTATION, time, pose.currentOrientationMillis(), State.CONFIRMED,
                    Map.of("pitchDegrees", angles.pitch(), "yawDegrees", angles.yaw(), "rollDegrees", angles.roll()),
                    pose.orientation().name(), null);
            hadEvents = true;
        }
        if (assessment.level() != (previousAssessment == null ? AssessmentLevel.IDLE : previousAssessment.level())) {
            add(Type.ASSESSMENT_LEVEL, time, null, State.TRANSITION, assessmentValues(assessment),
                    assessment.level().name(), null);
            hadEvents = true;
        }
        if (assessment.notifications() > (previousAssessment == null ? 0 : previousAssessment.notifications())) {
            add(Type.COMBINED_NOTIFICATION, time, null, State.CONFIRMED, assessmentValues(assessment),
                    assessment.level().name(), null);
            hadEvents = true;
        }
        if (calibration.state() == CalibrationService.State.SUCCEEDED && earCalibration != calibration.state()) {
            add(Type.EAR_CALIBRATION, time, null, State.COMPLETED,
                    Map.of("baselineEar", calibration.baseline(), "samples", (double) calibration.samples()), "", null);
            hadEvents = true;
        }
        if (pose.calibration().state() == PoseCalibrationResult.State.SUCCEEDED
                && (previousPose == null || previousPose.calibration().state() != pose.calibration().state())) {
            var neutral = pose.calibration().neutral().orElseThrow();
            add(Type.POSE_CALIBRATION, time, null, State.COMPLETED,
                    Map.of("pitchDegrees", neutral.pitch(), "yawDegrees", neutral.yaw(), "rollDegrees", neutral.roll(),
                            "samples", (double) pose.calibration().samples()), "", null);
            hadEvents = true;
        }

        var angles = pose.relative().orElse(null);
        var sample = new SessionSample(time, finite(assessment.score().orElse(Double.NaN)),
                tracking ? finite(reading.eyeMetrics().averageEAR()) : null, finite(fatigue.mouth().mar()),
                finite(fatigue.rollingClosurePercent()), angles == null ? null : angles.pitch(),
                angles == null ? null : angles.yaw(), angles == null ? null : angles.roll(), tracking,
                fatigue.eyeSegment(), fatigue.mouthSegment(), pose.segment(), assessment.segment());
        boolean edge = lastSample == null || differentAvailability(lastSample, sample);
        if ((edge || hadEvents) && lastSample != null) {
            retainBoundary(lastSample);
        }
        if (edge || hadEvents || time - lastRegular >= interval) {
            retain(sample, edge || hadEvents);
            lastRegular = time;
        }
        lastSample = sample;

        long delta = time - previousTime;
        if (!settingsChanged && previousAssessment != null && assessment.score().isPresent()
                && previousAssessment.score().isPresent() && assessment.segment() == previousAssessment.segment()
                && delta > 0 && delta <= reading.settings().maximumObservationGapMillis()) {
            for (var evidence : previousAssessment.evidence()) {
                pointMillis.merge(evidence.indicator(), evidence.points() * delta, Double::sum);
            }
            contributionMillis += delta;
        }
        previous = reading;
        previousAssessment = assessment;
        previousPose = pose;
        earCalibration = calibration.state();
        previousTime = time;
    }

    private static boolean differentAvailability(SessionSample a, SessionSample b) {
        return a.tracking() != b.tracking() || a.eyeSegment() != b.eyeSegment()
                || a.mouthSegment() != b.mouthSegment() || a.poseSegment() != b.poseSegment()
                || a.assessmentSegment() != b.assessmentSegment()
                || (a.ear() == null) != (b.ear() == null) || (a.mar() == null) != (b.mar() == null)
                || (a.closurePercent() == null) != (b.closurePercent() == null)
                || (a.pitchDegrees() == null) != (b.pitchDegrees() == null)
                || (a.fatigueScore() == null) != (b.fatigueScore() == null);
    }

    private void retainBoundary(SessionSample sample) {
        if (!samples.isEmpty() && samples.getLast().sample() == sample) {
            if (!samples.getLast().priority()) {
                samples.set(samples.size() - 1, new Point(sample, true));
                regularCount--;
            }
        } else {
            retain(sample, true);
        }
    }

    private void retain(SessionSample sample, boolean priority) {
        if (samples.size() == SessionRecord.MAX_SAMPLES && regularCount > 0) {
            interval = Math.min(interval * 2, TimeUnit.DAYS.toMillis(1));
            int index = 0;
            var iterator = samples.listIterator();
            while (iterator.hasNext()) {
                Point point = iterator.next();
                if (!point.priority() && index++ % 2 == 0) {
                    iterator.remove();
                    regularCount--;
                }
            }
        }
        if (samples.size() < SessionRecord.MAX_SAMPLES) {
            samples.add(new Point(sample, priority));
            if (!priority) {
                regularCount++;
            }
        } else if (priority) {
            omittedPrioritySamples++;
        }
    }

    private void add(Type type, long at, Long duration, State state, Map<String, Double> values, String detail,
                     Configuration next) {
        if (events.size() == SessionRecord.MAX_EVENTS) {
            omittedEvents++;
            return;
        }
        events.add(new SessionEvent(UUID.randomUUID(), type, at, duration, state, values, detail, next));
    }

    private void closeExtended(State state, long duration) {
        finishEvent(extendedIndex, state, duration);
        extendedIndex = -1;
    }

    private void finishEvent(int index, State state, long duration) {
        var event = events.get(index);
        events.set(index, new SessionEvent(event.id(), event.type(), event.timeMillis(), duration,
                state, event.measurements(), event.detail(), null));
    }

    public SessionRecord finish(SessionSummary summary, SessionRecord.Completion completion) {
        if (extendedIndex >= 0) {
            closeExtended(State.INTERRUPTED, previous.eyeClosureMillis());
        }
        if (yawnIndex >= 0) {
            finishEvent(yawnIndex, State.INTERRUPTED, previous.fatigue().mouth().openingMillis());
            yawnIndex = -1;
        }
        if (lastSample != null) {
            retainBoundary(lastSample);
        }
        var contributions = new EnumMap<Indicator, Double>(Indicator.class);
        if (contributionMillis > 0) {
            pointMillis.forEach((indicator, points) -> contributions.put(indicator, points / contributionMillis));
        }
        return new SessionRecord(SessionRecord.SCHEMA_VERSION, AppVersion.current(), id, startedAt, completion,
                summary, initial, configuration, events, samples.stream().map(Point::sample).toList(),
                omittedEvents, omittedPrioritySamples, interval, contributions);
    }

    private static Map<String, Double> assessmentValues(FatigueAssessment assessment) {
        var values = new LinkedHashMap<String, Double>();
        values.put("availableWeight", assessment.availableWeight());
        assessment.score().ifPresent(value -> values.put("score", value));
        for (var evidence : assessment.evidence()) {
            if (evidence.available()) {
                values.put(evidence.indicator().name(), evidence.points());
            }
        }
        return values;
    }

    private static Map<String, Double> ear(MonitoringResult result) {
        return result.eyeMetrics().trackingValid() ? Map.of("ear", result.eyeMetrics().averageEAR()) : Map.of();
    }

    private static Long value(OptionalLong value) { return value.isPresent() ? value.getAsLong() : null; }
    private static Double finite(double value) { return Double.isFinite(value) ? value : null; }
    private static long millis(long nanos) { return TimeUnit.NANOSECONDS.toMillis(nanos); }
}
