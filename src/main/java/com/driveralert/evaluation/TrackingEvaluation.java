package com.driveralert.evaluation;

import com.driveralert.analytics.SessionEvent;
import com.driveralert.capture.InputSource;
import com.driveralert.model.DetectionProfile;
import com.driveralert.model.DistractionSettings;
import com.driveralert.model.FatigueSettings;
import com.driveralert.model.MonitoringSettings;
import com.driveralert.model.MouthMetrics.Status;
import com.driveralert.model.VisionSettings;
import com.driveralert.model.VisionSettings.Provider;
import com.driveralert.service.MonitoringService;
import com.driveralert.storage.AtomicFiles;
import com.driveralert.storage.SessionSerializer;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

final class TrackingEvaluation {
    enum Condition {
        FRONTAL, TURN_LEFT, TURN_RIGHT, LOOK_UP, LOOK_DOWN, TILT, MOVE, DIM_LIGHT, GLASSES, SPEECH, SMILE,
        LAUGHTER, BRIEF_OPEN, SUSTAINED_OPEN, SIMULATED_YAWN, OCCLUSION, ABSENT, REAPPEARANCE, MULTIPLE_FACES
    }

    enum MouthLabel { OPEN, CLOSED, UNLABELED }

    public record Interval(long startMillis, long endMillis, Condition condition, MouthLabel mouth) {
        public Interval {
            if (startMillis < 0 || endMillis <= startMillis || condition == null || mouth == null) {
                throw new IllegalArgumentException("Invalid tracking annotation interval.");
            }
        }
    }

    public record Manifest(int schemaVersion, String recording, Provider requestedProvider, boolean runPhoneDetector,
                           long yawnToleranceMillis, List<Interval> intervals, List<EventMatcher.Reference> yawns) {
        public Manifest {
            intervals = List.copyOf(intervals);
            yawns = List.copyOf(yawns);
            if (schemaVersion != 1 || recording == null || recording.isBlank() || Path.of(recording).isAbsolute()
                    || requestedProvider == null || yawnToleranceMillis < 0 || yawnToleranceMillis > 30_000
                    || intervals.isEmpty() || yawns.stream().anyMatch(event -> event.type() != SessionEvent.Type.YAWN)
                    || yawns.stream().map(EventMatcher.Reference::id).distinct().count() != yawns.size()) {
                throw new IllegalArgumentException("Invalid tracking evaluation manifest.");
            }
            long previousEnd = 0;
            for (var interval : intervals) {
                if (interval.startMillis() < previousEnd) {
                    throw new IllegalArgumentException("Tracking intervals must be ordered and may not overlap.");
                }
                previousEnd = interval.endMillis();
            }
        }
    }

    public record Coverage(long frames, long faceFrames, long bilateralEyeFrames, long mouthFrames,
                           long poseFrames, long irisFrames, long labeledMouthFrames,
                           long correctMouthFrames, long unavailableLabeledMouthFrames,
                           Double faceCoverage, Double mouthCoverage, Double mouthAccuracy) {}

    public record Reacquisition(long expectedMillis, Long latencyMillis) {}

    public record Report(String provider, long minimumYawnMillis, long frames, long detectorRuns, Double processingFps,
                         Double detectorP50Millis, Double detectorP95Millis,
                         Double landmarkP50Millis, Double landmarkP95Millis, Double faceInferenceP95Millis,
                         Double faceInferenceMeanMillis, Double faceInferenceP50Millis,
                         Coverage overall, Map<Condition, Coverage> byCondition, List<Reacquisition> reacquisition,
                         EvaluationMetrics yawns, Long speechFalsePositives) {}

    private static final class Counts {
        long frames;
        long faces;
        long eyes;
        long mouths;
        long poses;
        long irises;
        long labeled;
        long correct;
        long unavailable;

        void add(MonitoringService.Snapshot snapshot, Status mouth, MouthLabel label) {
            frames++;
            var features = snapshot.vision().features();
            if (features.face()) faces++;
            if (snapshot.detection().eyeMetrics().trackingValid()) eyes++;
            if (features.pose()) poses++;
            if (features.iris()) irises++;
            boolean valid = mouth != Status.UNAVAILABLE;
            if (valid) mouths++;
            if (label != MouthLabel.UNLABELED) {
                labeled++;
                if (!valid) unavailable++;
                else if ((mouth != Status.NORMAL) == (label == MouthLabel.OPEN)) correct++;
            }
        }

        Coverage report() {
            return new Coverage(frames, faces, eyes, mouths, poses, irises, labeled, correct, unavailable,
                    ratio(faces, frames), ratio(mouths, frames), ratio(correct, labeled));
        }
    }

    private static final class Sampling {
        final Counts overall = new Counts();
        final Map<Condition, Counts> conditions = new EnumMap<>(Condition.class);
        final Map<Interval, Long> reacquired = new java.util.HashMap<>();
        final List<Long> detector = new ArrayList<>();
        final List<Long> landmark = new ArrayList<>();
        final List<Long> inference = new ArrayList<>();
        final List<Interval> intervals;
        int intervalIndex;
        long processing;
        long firstTime = Long.MIN_VALUE;
        long lastTime;

        Sampling(List<Interval> intervals) { this.intervals = intervals; }

        void add(MonitoringService.FramePerformance frame, MonitoringService.Snapshot snapshot) {
            if (firstTime == Long.MIN_VALUE) firstTime = frame.sourceNanos();
            long time = Math.max(0, (frame.sourceNanos() - firstTime) / 1_000_000);
            lastTime = time;
            while (intervalIndex < intervals.size() && intervals.get(intervalIndex).endMillis() <= time) intervalIndex++;
            var interval = intervalIndex < intervals.size() ? intervals.get(intervalIndex) : null;
            if (interval != null && interval.startMillis() > time) interval = null;

            var mouth = snapshot.detection().fatigue().mouth().status();
            var label = interval == null ? MouthLabel.UNLABELED : interval.mouth();
            overall.add(snapshot, mouth, label);
            if (interval != null) {
                conditions.computeIfAbsent(interval.condition(), ignored -> new Counts())
                        .add(snapshot, mouth, label);
                if (interval.condition() == Condition.REAPPEARANCE && snapshot.vision().features().face()) {
                    reacquired.putIfAbsent(interval, time - interval.startMillis());
                }
            }
            processing += frame.processingNanos();
            if (frame.faceNanos() > 0) detector.add(frame.faceNanos());
            if (frame.landmarkNanos() > 0) landmark.add(frame.landmarkNanos());
            if (frame.faceNanos() + frame.landmarkNanos() > 0) inference.add(frame.faceNanos() + frame.landmarkNanos());
        }

        Report report(String provider, long minimumYawnMillis, Manifest manifest, List<SessionEvent> events) {
            var metrics = EventMatcher.match(SessionEvent.Type.YAWN, manifest.yawns(), events, manifest.yawnToleranceMillis());
            long speech = metrics.falsePositives().stream().filter(event -> intervals.stream()
                    .anyMatch(interval -> interval.condition() == Condition.SPEECH
                            && interval.startMillis() < event.timeMillis()
                            && interval.endMillis() > event.timeMillis() - (event.durationMillis() == null ? 0 : event.durationMillis())))
                    .count();
            var byCondition = new EnumMap<Condition, Coverage>(Condition.class);
            conditions.forEach((condition, counts) -> byCondition.put(condition, counts.report()));
            var reacquisition = intervals.stream().filter(interval -> interval.condition() == Condition.REAPPEARANCE)
                    .map(interval -> new Reacquisition(interval.startMillis(), reacquired.get(interval))).toList();
            detector.sort(Long::compare);
            landmark.sort(Long::compare);
            inference.sort(Long::compare);
            double meanInference = inference.stream().mapToLong(Long::longValue).average().orElse(Double.NaN);
            return new Report(provider, minimumYawnMillis, overall.frames, detector.size(), ratio(overall.frames * 1_000_000_000L, processing),
                    percentile(detector, .50), percentile(detector, .95), percentile(landmark, .50),
                    percentile(landmark, .95), percentile(inference, .95),
                    inference.isEmpty() ? null : meanInference / 1_000_000,
                    percentile(inference, .50), overall.report(), byCondition, reacquisition,
                    EvaluationMetrics.calculate(metrics), conditions.containsKey(Condition.SPEECH) ? speech : null);
        }
    }

    private TrackingEvaluation() {}

    static void command(String[] arguments) throws Exception {
        if (arguments.length < 4 || arguments.length > 5) {
            throw new IllegalArgumentException("Usage: tracking-annotations MANIFEST MODEL_DIRECTORY OUTPUT_JSON [MIN_YAWN_MS]");
        }
        var fatigue = FatigueSettings.defaults();
        if (arguments.length == 5) {
            fatigue = new FatigueSettings(fatigue.mouthOpenThreshold(), fatigue.mouthCloseThreshold(),
                    Long.parseLong(arguments[4]), fatigue.windowMillis(), fatigue.minimumValidMillis(),
                    fatigue.minimumCoverage());
        }
        Path path = Path.of(arguments[1]).toRealPath();
        Manifest manifest;
        try (var input = Files.newInputStream(path)) {
            manifest = SessionSerializer.read(input, Manifest.class);
        }
        Path clip = path.getParent().resolve(manifest.recording()).toRealPath();
        if (!clip.startsWith(path.getParent()) || !Files.isRegularFile(clip)) {
            throw new IOException("Use a local recording inside the manifest directory.");
        }
        var sampling = new Sampling(manifest.intervals());
        var activeService = new AtomicReference<MonitoringService>();
        try (var service = new MonitoringService(Path.of(arguments[2]), MonitoringSettings.defaults(), false,
                frame -> sampling.add(frame, activeService.get().latest()))) {
            activeService.set(service);
            var defaults = VisionSettings.defaults();
            service.configureVision(new VisionSettings(manifest.requestedProvider(), false, false, false,
                    manifest.runPhoneDetector(), false, defaults.phoneConfidence(), defaults.phoneIntervalMillis()),
                    DistractionSettings.defaults());
            service.selectSource(InputSource.video(clip));
            service.configure(DetectionProfile.defaults(), fatigue);
            if (!service.start()) throw new IOException("Could not start tracking evaluation.");
            service.whenIdle().get();
            var snapshot = service.latest();
            var record = service.completedRecord();
            if (snapshot.state() != MonitoringService.State.COMPLETED || record == null || sampling.overall.frames == 0) {
                throw new IOException("Tracking evaluation failed: " + snapshot.error());
            }
            var provider = record.distraction().provider();
            if (manifest.requestedProvider() != Provider.AUTO && !manifest.requestedProvider().name().equals(provider)) {
                throw new IOException("Requested " + manifest.requestedProvider() + " but opened " + provider);
            }
            if (record.omittedEvents() > 0 || manifest.intervals().getLast().startMillis() > sampling.lastTime
                    || manifest.yawns().stream().anyMatch(reference -> reference.timeMillis() > sampling.lastTime)) {
                throw new IOException("Use a recording with a complete event timeline covering the annotations.");
            }
            var report = sampling.report(provider, fatigue.minimumYawnMillis(), manifest, record.events());
            AtomicFiles.write(Path.of(arguments[3]).toAbsolutePath(), true, stream -> SessionSerializer.write(stream, report));
        }
    }

    private static Double percentile(List<Long> values, double percentile) {
        if (values.isEmpty()) return null;
        return values.get((int) Math.ceil(percentile * values.size()) - 1) / 1_000_000.0;
    }

    private static Double ratio(long value, long denominator) {
        return denominator == 0 ? null : (double) value / denominator;
    }
}
