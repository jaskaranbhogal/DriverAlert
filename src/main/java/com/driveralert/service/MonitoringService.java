package com.driveralert.service;

import com.driveralert.analytics.SessionRecord;
import com.driveralert.calibration.CalibrationProfile;
import com.driveralert.calibration.CalibrationProfile.Step;
import com.driveralert.calibration.CalibrationWizard;
import com.driveralert.storage.AppData;
import com.driveralert.storage.CalibrationStore;
import com.driveralert.capture.FrameSource;
import com.driveralert.capture.InputSource;
import com.driveralert.capture.VideoFileSource;
import com.driveralert.capture.WebcamSource;
import com.driveralert.detection.CalibrationService;
import com.driveralert.detection.CalibrationService.Progress;
import com.driveralert.detection.EyeAspectRatio;
import com.driveralert.detection.MouthAspectRatio;
import com.driveralert.detection.MouthCalibration;
import com.driveralert.detection.TimedSmoother;
import com.driveralert.model.AssessmentLevel;
import com.driveralert.model.AssessmentSettings;
import com.driveralert.model.DetectionProfile;
import com.driveralert.model.FatigueAssessment;
import com.driveralert.model.DriverStatus;
import com.driveralert.model.EyeMetrics;
import com.driveralert.model.FatigueMetrics;
import com.driveralert.model.FatigueSettings;
import com.driveralert.model.HeadPoseEstimate;
import com.driveralert.model.HeadPoseMetrics;
import com.driveralert.model.HeadPoseSettings;
import com.driveralert.model.MonitoringResult;
import com.driveralert.model.MonitoringSettings;
import com.driveralert.model.Point2D;
import com.driveralert.model.PoseCalibrationResult;
import com.driveralert.model.SessionSummary;
import com.driveralert.service.SessionAnalysis.Action;
import com.driveralert.service.SessionAnalysis.Control;
import com.driveralert.util.ImageConverter;
import com.driveralert.util.ModelLoader;
import com.driveralert.detection.DistractionTracker;
import com.driveralert.detection.GazeTracker;
import com.driveralert.model.DistractionReading;
import com.driveralert.model.DistractionSettings;
import com.driveralert.model.VisionSettings;
import com.driveralert.model.VisionStatus;
import com.driveralert.vision.FaceContinuity;
import com.driveralert.vision.FaceMeshGeometry;
import com.driveralert.vision.LegacyVisionProvider;
import com.driveralert.vision.ModernVisionProvider;
import com.driveralert.vision.MeshMouth;
import com.driveralert.vision.PhoneDetector;
import com.driveralert.vision.PhoneSampling;
import com.driveralert.vision.VisionProvider;
import com.driveralert.vision.FrameAnnotator;
import com.driveralert.vision.HeadPoseEstimator;
import com.driveralert.vision.LandmarkDetector;
import java.io.IOException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import org.bytedeco.opencv.opencv_core.Mat;
import org.bytedeco.opencv.opencv_core.RectVector;

public final class MonitoringService implements AutoCloseable {
    public enum State { IDLE, STARTING, RUNNING, STOPPING, COMPLETED, FAILED }

    public record Snapshot(
            State state, String tracking, int landmarks, double fps, String error,
            ImageConverter.Preview preview, long timestampNanos, MonitoringResult detection,
            InputSource source, DetectionProfile profile, Progress calibration, HeadPoseMetrics pose,
            FatigueAssessment assessment, VisionStatus vision, DistractionReading distraction) {

        public Snapshot(State state, String tracking, int landmarks, double fps, String error,
                        ImageConverter.Preview preview, long timestampNanos, MonitoringResult detection) {
            this(state, tracking, landmarks, fps, error, preview, timestampNanos, detection,
                    InputSource.webcam(), DetectionProfile.defaults(), Progress.idle());
        }

        public Snapshot(State state, String tracking, int landmarks, double fps, String error,
                        ImageConverter.Preview preview, long timestampNanos, MonitoringResult detection,
                        InputSource source, DetectionProfile profile, Progress calibration) {
            this(state, tracking, landmarks, fps, error, preview, timestampNanos, detection, source, profile,
                    calibration, HeadPoseMetrics.empty(HeadPoseSettings.defaults()));
        }

        public Snapshot(State state, String tracking, int landmarks, double fps, String error,
                        ImageConverter.Preview preview, long timestampNanos, MonitoringResult detection,
                        InputSource source, DetectionProfile profile, Progress calibration, HeadPoseMetrics pose) {
            this(state, tracking, landmarks, fps, error, preview, timestampNanos, detection, source, profile,
                    calibration, pose, FatigueAssessment.idle(AssessmentSettings.defaults(), timestampNanos));
        }

        public Snapshot(State state, String tracking, int landmarks, double fps, String error,
                        ImageConverter.Preview preview, long timestampNanos, MonitoringResult detection,
                        InputSource source, DetectionProfile profile, Progress calibration, HeadPoseMetrics pose,
                        FatigueAssessment assessment) {
            this(state, tracking, landmarks, fps, error, preview, timestampNanos, detection, source, profile,
                    calibration, pose, assessment, VisionStatus.idle(false, false), DistractionReading.empty(timestampNanos));
        }

        public DistractionReading distractionAt(long now) {
            return state == State.RUNNING && !isStale(now) && !isDetectionStale(now) ? distraction : distraction.stale();
        }

        public VisionStatus visionAt(long now) {
            return state == State.RUNNING && !isStale(now) && !isDetectionStale(now) ? vision : vision.stale();
        }

        public Snapshot {
            Objects.requireNonNull(assessment, "Fatigue assessment is required");
            Objects.requireNonNull(pose, "Head pose metrics are required");
            Objects.requireNonNull(detection, "Detection result is required");
            Objects.requireNonNull(source, "Input source is required");
            Objects.requireNonNull(profile, "Detection profile is required");
            Objects.requireNonNull(calibration, "Calibration progress is required");
        }

        public Snapshot(State state, String tracking, int landmarks, double fps, String error,
                        ImageConverter.Preview preview, long timestampNanos) {
            this(state, tracking, landmarks, fps, error, preview, timestampNanos,
                    withoutDetection(state, timestampNanos, fps, MonitoringSettings.defaults()));
        }

        public boolean isStale(long now) {
            long elapsed = now - timestampNanos;
            return switch (state) {
                case RUNNING, STOPPING -> elapsed >= Duration.ofSeconds(3).toNanos();
                case STARTING -> elapsed >= Duration.ofSeconds(20).toNanos();
                default -> false;
            };
        }

        public boolean isDetectionStale(long now) {
            return state == State.RUNNING && now - timestampNanos
                    > TimeUnit.MILLISECONDS.toNanos(detection.settings().maximumObservationGapMillis());
        }

        /** Effective detection for display or an alert consumer polling the latest snapshot. */
        public MonitoringResult detectionAt(long now) {
            return isDetectionStale(now) ? detection.trackingLost() : detection;
        }

        public HeadPoseMetrics poseAt(long now) {
            return state == State.RUNNING && !isStale(now) && !isDetectionStale(now) ? pose
                    : pose.withoutObservation(pose.settings(), pose.calibration());
        }

        public FatigueAssessment assessmentAt(long now) {
            if (state != State.RUNNING) {
                return assessment.level() == AssessmentLevel.IDLE ? assessment
                        : assessment.withoutObservation(assessment.settings(), AssessmentLevel.IDLE, null);
            }
            return isStale(now) || isDetectionStale(now)
                    ? assessment.withoutObservation(assessment.settings(), AssessmentLevel.INSUFFICIENT_DATA,
                            FatigueAssessment.Reason.STALE) : assessment;
        }

        private static Snapshot status(State state, String error, InputSource source, DetectionProfile profile,
                                       FatigueSettings fatigue, HeadPoseSettings pose, AssessmentSettings assessment, VisionStatus vision) {
            long now = System.nanoTime();
            return new Snapshot(state, "Unavailable", 0, 0, error, null, now,
                    withoutDetection(state, now, 0, profile.effective()).withFatigue(FatigueMetrics.empty(fatigue)),
                    source, profile, Progress.idle(), HeadPoseMetrics.empty(pose), FatigueAssessment.idle(assessment, now),
                    vision, DistractionReading.empty(now));
        }

        private static MonitoringResult withoutDetection(State state, long timestamp, double fps,
                                                         MonitoringSettings settings) {
            DriverStatus status = switch (state) {
                case FAILED -> DriverStatus.ERROR;
                case RUNNING -> DriverStatus.TRACKING_LOST;
                default -> DriverStatus.IDLE;
            };
            return MonitoringResult.withoutObservation(status, timestamp, fps, settings);
        }
    }

    @FunctionalInterface
    interface Session {
        void run(BooleanSupplier stopping, Consumer<Snapshot> publish) throws IOException, InterruptedException;
    }

    private static final System.Logger LOG = System.getLogger(MonitoringService.class.getName());
    private final AtomicReference<Snapshot> latest;
    private Control control;
    private InputSource source = InputSource.webcam();
    private ObservationPipeline pipeline;
    private long sessionStarted;
    private Control appliedControl;
    private CalibrationWizard calibrationWizard;
    private CalibrationStore calibrationStore;
    private ExecutorService calibrationWriter;
    private volatile String calibrationStorageMessage = "";
    private final Map<VisionSettings.Provider, CalibrationProfile> calibrations =
            new EnumMap<>(VisionSettings.Provider.class);
    private boolean automaticEyes = true;
    private AssessmentSettings assessmentSettings = AssessmentSettings.defaults();
    private long assessmentRevision;
    private PoseAnalysis.Control poseControl = new PoseAnalysis.Control(HeadPoseSettings.defaults(), PoseAnalysis.Action.APPLY);
    private long stopTime;
    private volatile SessionRecord completedRecord;
    private volatile SessionRecord latestRecord;
    private volatile Consumer<SessionRecord> completionListener = ignored -> {};
    private final ExecutorService executor = Executors.newSingleThreadExecutor(task -> {
        Thread worker = new Thread(task, "driveralert-monitoring");
        worker.setDaemon(true);
        return worker;
    });
    private final Map<VisionSettings.Provider, MouthCalibration.Thresholds> manualMouthProfiles =
            new EnumMap<>(VisionSettings.Provider.class);
    private boolean automaticMouth = true;
    private boolean resetMouth;
    private boolean calibrationBoundary;

    private VisionSettings visionSettings = VisionSettings.defaults();
    private DistractionSettings distractionSettings = DistractionSettings.defaults();
    private final Path modelDirectory;
    private final Session session;
    private final Consumer<FramePerformance> performance;
    private final boolean paceVideo;

    /** Per-frame work timings exclude frame read and deliberate video pacing. Zero means the phase did not run. */
    public record FramePerformance(int width, int height, long sourceNanos, long processingNanos,
                                   long faceNanos, long landmarkNanos, long poseNanos,
                                   long assessmentNanos, long imageNanos, boolean landmarksAvailable, long objectNanos) {
        public FramePerformance(int width, int height, long sourceNanos, long processingNanos, long faceNanos,
                                long landmarkNanos, long poseNanos, long assessmentNanos, long imageNanos,
                                boolean landmarksAvailable) {
            this(width, height, sourceNanos, processingNanos, faceNanos, landmarkNanos, poseNanos,
                    assessmentNanos, imageNanos, landmarksAvailable, 0);
        }
    }
    private volatile boolean landmarkOverlay = true;
    private volatile boolean mouthOverlay;

    // Access these lifecycle fields only under this service's monitor.
    private boolean active;
    private boolean stopRequested;
    private boolean closed;
    private Thread worker;
    private CompletableFuture<Void> idle = CompletableFuture.completedFuture(null);

    public MonitoringService(Path modelDirectory) {
        this(modelDirectory, AppData.directory());
    }

    public MonitoringService(Path modelDirectory, Path dataDirectory) {
        this(modelDirectory, MonitoringSettings.defaults());
        enableCalibrationStorage(dataDirectory);
    }

    private void enableCalibrationStorage(Path dataDirectory) {
        calibrationStore = new CalibrationStore(dataDirectory);
        calibrationWriter = Executors.newSingleThreadExecutor(Thread.ofPlatform().name("driveralert-calibration-save").factory());
        try {
            calibrations.putAll(calibrationStore.load());
        } catch (IOException e) {
            calibrationStorageMessage = "Saved calibrations could not be loaded.";
            LOG.log(System.Logger.Level.WARNING, calibrationStorageMessage, e);
        }
    }

    public MonitoringService(Path modelDirectory, MonitoringSettings settings) {
        this(modelDirectory, settings, true, null);
    }

    public MonitoringService(Path modelDirectory, MonitoringSettings settings, boolean paceVideo,
                             Consumer<FramePerformance> performance) {
        this.paceVideo = paceVideo;
        this.performance = performance;
        this.modelDirectory = Objects.requireNonNull(modelDirectory, "Model directory is required");
        control = new Control(new DetectionProfile(DetectionProfile.Mode.DEFAULT, settings, 0, Double.NaN), Action.APPLY);
        latest = new AtomicReference<>(lifecycleSnapshot(State.IDLE, ""));
        session = (stopping, ignored) -> monitor(modelDirectory, stopping);
    }

    MonitoringService(Session session) {
        this.paceVideo = true;
        this.performance = null;
        modelDirectory = null;
        control = new Control(DetectionProfile.defaults(), Action.APPLY);
        latest = new AtomicReference<>(lifecycleSnapshot(State.IDLE, ""));
        this.session = Objects.requireNonNull(session);
    }

    MonitoringService(Session session, Path dataDirectory) {
        this(session);
        enableCalibrationStorage(dataDirectory);
    }

    public synchronized boolean start() {
        if (closed || active) {
            return false;
        }
        active = true;
        calibrationWizard = null;
        appliedControl = null;
        resetMouth = false;
        calibrationBoundary = false;
        idle = new CompletableFuture<>();
        stopRequested = false;
        control = new Control(control.profile(), control.fatigue(), Action.APPLY);
        sessionStarted = System.nanoTime();
        pipeline = newPipeline(control.profile(), effectiveMouthSettings(mouthSettingsProvider(), null), null);
        poseControl = new PoseAnalysis.Control(poseControl.settings(), PoseAnalysis.Action.APPLY);
        latest.set(lifecycleSnapshot(State.STARTING, ""));
        executor.execute(this::runSession);
        return true;
    }

    public synchronized void stop() {
        if (active && !stopRequested) {
            stopRequested = true;
            cancelCalibration();
            stopTime = System.nanoTime();
            latest.set(lifecycleSnapshot(State.STOPPING, ""));
            if (worker != null) {
                worker.interrupt();
            }
        }
    }

    /** Source selection is accepted after the previous worker has released its source. */
    public synchronized boolean selectSource(InputSource selected) {
        Objects.requireNonNull(selected);
        if (active || closed) {
            return false;
        }
        source = selected;
        latest.set(lifecycleSnapshot(State.IDLE, ""));
        return true;
    }

    public synchronized void configure(DetectionProfile profile) {
        configure(profile, control.fatigue());
    }

    public synchronized void configure(DetectionProfile profile, FatigueSettings fatigue) {
        if (closed || stopRequested && active) {
            return;
        }
        Objects.requireNonNull(profile);
        automaticEyes = profile.mode() == DetectionProfile.Mode.CALIBRATED;
        // Offline evaluation supplies its own explicit threshold configuration.
        if (automaticEyes && !(source.isVideo() && calibrationStore == null)) {
            profile = profile.edited(DetectionProfile.Mode.DEFAULT, 0, 0, profile.sensitivityPercent(),
                    profile.base().cautionMillis(), profile.base().warningMillis());
        }
        changeControl(new Control(profile, Objects.requireNonNull(fatigue), Action.APPLY));
    }

    public synchronized boolean calibrate() {
        return startCalibration(Step.EYES);
    }

    public synchronized boolean startCalibration(Step step) {
        var snapshot = latest.get();
        if (!canCalibrate() || calibrationActive()) return false;
        calibrationWizard = new CalibrationWizard(snapshot.vision().active(), step);
        assessmentRevision++;
        var previous = snapshot.detection();
        var detection = new MonitoringResult(DriverStatus.CALIBRATING,
                EyeMetrics.unavailable(previous.eyeMetrics().timestampNanos()), 0, previous.blinkCount(),
                previous.warningCount(), snapshot.fps(), previous.settings(),
                previous.fatigue().withoutObservation(previous.fatigue().settings()));
        latest.set(new Snapshot(State.RUNNING, snapshot.tracking(), snapshot.landmarks(), snapshot.fps(),
                snapshot.error(), snapshot.preview(), snapshot.timestampNanos(), detection, source, snapshot.profile(),
                Progress.idle(), snapshot.pose().withoutObservation(poseControl.settings(), snapshot.pose().calibration()),
                pausedAssessment(snapshot, true), snapshot.vision(), snapshot.distraction().stale()));
        return true;
    }

    public synchronized boolean canCalibrate() {
        var snapshot = latest.get();
        return !closed && !stopRequested && !source.isVideo() && snapshot.state() == State.RUNNING
                && snapshot.vision().active() != null;
    }

    public synchronized CalibrationWizard.Status calibrationStatus() {
        return calibrationWizard == null ? null : calibrationWizard.status();
    }

    private boolean calibrationActive() {
        return calibrationWizard != null && calibrationWizard.active();
    }

    public synchronized void captureCalibration() {
        if (calibrationActive()) calibrationWizard.capture();
    }

    public synchronized void nextCalibration() {
        if (calibrationActive()) {
            calibrationWizard.next();
            calibrationBoundary = !calibrationActive() && !pipeline.paused();
        }
    }

    public synchronized void skipCalibration() {
        if (calibrationActive()) {
            calibrationWizard.skip();
            calibrationBoundary = !calibrationActive() && !pipeline.paused();
        }
    }

    public synchronized void cancelCalibration() {
        if (calibrationActive()) {
            calibrationWizard.cancel();
            // Also break episodes when a wizard opens and closes between two frames.
            calibrationBoundary = !pipeline.paused();
        }
    }

    public synchronized CalibrationProfile compatibleCalibration() {
        var vision = latest.get().vision();
        if (vision.active() != null) return matchingCalibration(vision.active(), vision.version());
        var provider = mouthSettingsProvider();
        return matchingCalibration(provider, provider == VisionSettings.Provider.MODERN
                ? ModernVisionProvider.MODEL_VERSION : LegacyVisionProvider.MODEL_VERSION);
    }

    public synchronized boolean supportsGazeCalibration() {
        return mouthSettingsProvider() == VisionSettings.Provider.MODERN;
    }

    public synchronized boolean hasStoredCalibrations() {
        return !calibrationStorageMessage.isEmpty() || calibrations.values().stream().anyMatch(profile ->
                profile.eyes() != null || profile.mouth() != null || profile.pose() != null || profile.gaze() != null);
    }

    private CalibrationProfile matchingCalibration(VisionSettings.Provider provider, String modelVersion) {
        var stored = calibrations.get(provider);
        return stored != null && stored.modelVersion().equals(modelVersion) ? stored : null;
    }

    public synchronized void resetCalibration(Step step) {
        if (closed || calibrationActive() || stopRequested && active) return;
        var profile = compatibleCalibration();
        if (profile == null || !profile.has(step)) return;
        var updated = switch (step) {
            case EYES -> profile.withEyes(null);
            case MOUTH -> profile.withMouth(null);
            case POSE -> profile.withPose(null);
            case GAZE -> profile.withGaze(null);
        };
        saveReset(updated);
    }

    private void saveReset(CalibrationProfile updated) {
        if (updated.eyes() == null && updated.mouth() == null && updated.pose() == null && updated.gaze() == null) {
            calibrations.remove(updated.provider());
        } else {
            calibrations.put(updated.provider(), updated);
        }
        assessmentRevision++;
        persistCalibrations();
    }

    public synchronized void resetAllCalibrations() {
        if (closed || calibrationActive() || stopRequested && active || !hasStoredCalibrations()) return;
        calibrations.clear();
        assessmentRevision++;
        persistCalibrations();
    }

    public String calibrationStorageMessage() { return calibrationStorageMessage; }

    private void persistCalibrations() {
        if (calibrationWriter == null) return;
        var profiles = Map.copyOf(calibrations);
        calibrationWriter.execute(() -> {
            try {
                calibrationStore.save(profiles);
                calibrationStorageMessage = "";
            } catch (IOException e) {
                calibrationStorageMessage = "Calibration changes could not be saved.";
                LOG.log(System.Logger.Level.WARNING, calibrationStorageMessage, e);
            }
        });
    }

    private void changeControl(Control next) {
        assessmentRevision++;
        control = next;
        var before = latest.get();
        if (before.state() == State.RUNNING) {
            var previous = before.detection();
            var profile = source.isVideo() ? null : compatibleCalibration();
            var effective = effectiveEyeProfile(profile);
            var mouth = effectiveMouthSettings(before.vision().active(), profile);
            var fatigue = previous.fatigue().withoutObservation(mouth);
            boolean calibrating = calibrationActive();
            boolean onlyFatigue = next.action() == Action.APPLY && effective.equals(before.profile())
                    && !mouth.equals(previous.fatigue().settings()) && !calibrating;
            var detection = onlyFatigue ? previous.withFatigue(fatigue)
                    : new MonitoringResult(calibrating ? DriverStatus.CALIBRATING : DriverStatus.TRACKING_LOST,
                            EyeMetrics.unavailable(previous.eyeMetrics().timestampNanos()),
                            0, previous.blinkCount(), previous.warningCount(), before.fps(),
                            effective.effective(), fatigue);
            latest.set(new Snapshot(before.state(), before.tracking(), before.landmarks(), before.fps(),
                    before.error(), before.preview(), before.timestampNanos(), detection, source, effective,
                    Progress.idle(), before.pose(), pausedAssessment(before, calibrating),
                    before.vision(), before.distraction()));
        } else {
            latest.set(lifecycleSnapshot(before.state(), before.error()));
        }
    }

    public synchronized void configurePose(HeadPoseSettings settings) {
        if (!closed && !(stopRequested && active) && !settings.equals(poseControl.settings())) {
            cancelCalibration();
            changePoseControl(settings);
        }
    }

    public synchronized void resetPose() {
        if (!closed && !(stopRequested && active)) {
            resetCalibration(Step.POSE);
            configurePose(HeadPoseSettings.defaults());
        }
    }

    private void changePoseControl(HeadPoseSettings settings) {
        var before = latest.get();
        boolean affectsAssessment = !poseControl.settings().withAxes(settings.showAxes()).equals(settings);
        if (affectsAssessment) assessmentRevision++;
        poseControl = new PoseAnalysis.Control(settings, PoseAnalysis.Action.APPLY);
        latest.set(new Snapshot(before.state(), before.tracking(), before.landmarks(), before.fps(), before.error(),
                before.preview(), before.timestampNanos(), before.detection(), source, before.profile(),
                before.calibration(), before.pose().withoutObservation(settings, before.pose().calibration()),
                affectsAssessment ? pausedAssessment(before, calibrationActive())
                        : before.assessment(), before.vision(), before.distraction().stale()));
    }

    public synchronized void configureAssessment(AssessmentSettings settings) {
        Objects.requireNonNull(settings);
        if (closed || stopRequested && active || settings.equals(assessmentSettings)) {
            return;
        }
        assessmentSettings = settings;
        assessmentRevision++;
        var before = latest.get();
        boolean calibrating = before.detection().status() == DriverStatus.CALIBRATING
                || before.pose().calibration().state() == PoseCalibrationResult.State.COLLECTING;
        latest.set(new Snapshot(before.state(), before.tracking(), before.landmarks(), before.fps(), before.error(),
                before.preview(), before.timestampNanos(), before.detection(), source, before.profile(),
                before.calibration(), before.pose(), pausedAssessment(before, calibrating), before.vision(), before.distraction()));
    }

    private FatigueAssessment pausedAssessment(Snapshot before, boolean calibrating) {
        var level = before.state() != State.RUNNING ? AssessmentLevel.IDLE
                : calibrating ? AssessmentLevel.CALIBRATING : AssessmentLevel.COLLECTING_DATA;
        return before.assessment().withoutObservation(assessmentSettings, level, null);
    }

    private Snapshot lifecycleSnapshot(State state, String error) {
        return Snapshot.status(state, error, source, control.profile(), control.fatigue(), poseControl.settings(),
                assessmentSettings, VisionStatus.idle(modelPresent(ModelLoader.Model.YUNET)
                        && modelPresent(ModelLoader.Model.FACE_MESH), modelPresent(ModelLoader.Model.PHONE)));
    }

    private boolean modelPresent(ModelLoader.Model model) {
        return modelDirectory != null && model.installed(modelDirectory);
    }

    public synchronized VisionSettings visionSettings() { return visionSettings; }
    public synchronized DistractionSettings distractionSettings() { return distractionSettings; }

    public synchronized boolean configureVision(VisionSettings vision, DistractionSettings distraction) {
        if (active || closed) return false;
        visionSettings = Objects.requireNonNull(vision);
        distractionSettings = Objects.requireNonNull(distraction);
        return true;
    }

    public synchronized FatigueSettings manualFatigueSettings() {
        return applyMouthThresholds(manualMouthProfiles.get(mouthSettingsProvider()));
    }

    public synchronized void configureForCurrentProvider(DetectionProfile profile, FatigueSettings settings) {
        if (closed || stopRequested && active) return;
        var defaults = control.fatigue();
        manualMouthProfiles.put(mouthSettingsProvider(), new MouthCalibration.Thresholds(
                settings.mouthCloseThreshold(), settings.mouthOpenThreshold(), settings.wideMouthThreshold()));
        configure(profile, settings.withMouthThresholds(defaults.mouthCloseThreshold(), defaults.mouthOpenThreshold(),
                defaults.wideMouthThreshold()));
    }

    public synchronized void resetDetectionCalibrations() {
        manualMouthProfiles.clear();
        automaticMouth = true;
        var profile = compatibleCalibration();
        if (!closed && !calibrationActive() && profile != null && (profile.eyes() != null || profile.mouth() != null)) {
            saveReset(profile.withEyes(null).withMouth(null));
        }
    }

    private VisionSettings.Provider mouthSettingsProvider() {
        var activeProvider = latest.get().vision().active();
        if (activeProvider != null) return activeProvider;
        if (visionSettings.provider() != VisionSettings.Provider.AUTO) return visionSettings.provider();
        return latest.get().vision().modernInstalled() ? VisionSettings.Provider.MODERN : VisionSettings.Provider.LEGACY;
    }

    public synchronized boolean automaticMouth() { return automaticMouth; }

    public synchronized void useAutomaticMouth(boolean automatic) {
        if (automaticMouth != automatic) {
            automaticMouth = automatic;
            resetMouth = true;
            assessmentRevision++;
        }
    }

    private DetectionProfile effectiveEyeProfile(CalibrationProfile profile) {
        var eye = automaticEyes && profile != null ? profile.eyes() : null;
        return eye == null ? control.profile() : control.profile().calibrated(eye.baseline());
    }

    private FatigueSettings effectiveMouthSettings(VisionSettings.Provider provider, CalibrationProfile profile) {
        var mouth = automaticMouth && profile != null ? profile.mouth() : null;
        return applyMouthThresholds(mouth == null ? manualMouthProfiles.get(provider) : mouth.thresholds());
    }

    private ObservationPipeline newPipeline(DetectionProfile eyes, FatigueSettings mouth, CalibrationProfile selected) {
        return new ObservationPipeline(source.type(), sessionStarted, new SessionRecord.Configuration(
                eyes, mouth, poseControl.settings(), assessmentSettings,
                selected == null || selected.pose() == null ? null : selected.pose().neutral()));
    }

    private FatigueSettings applyMouthThresholds(MouthCalibration.Thresholds profile) {
        return profile == null ? control.fatigue()
                : control.fatigue().withMouthThresholds(profile.close(), profile.open(), profile.wide());
    }

    public SessionSummary completedSummary() {
        var record = completedRecord;
        return record == null ? null : record.summary();
    }

    public SessionRecord completedRecord() {
        return completedRecord;
    }

    public SessionRecord latestRecord() {
        return latestRecord;
    }

    /** Listeners enqueue follow-up work and must return immediately. */
    public void onCompletion(Consumer<SessionRecord> listener) {
        completionListener = Objects.requireNonNull(listener);
    }

    public Snapshot latest() {
        return latest.get();
    }

    public void setLandmarkOverlay(boolean visible) {
        landmarkOverlay = visible;
    }

    public void setMouthOverlay(boolean visible) {
        mouthOverlay = visible;
    }

    private synchronized boolean stopping() {
        return stopRequested || Thread.currentThread().isInterrupted();
    }

    private synchronized void publish(Snapshot snapshot) {
        if (!stopRequested) {
            latest.set(snapshot);
        }
    }

    synchronized long publishFrame(EyeMetrics eyes, double mar, HeadPoseEstimate estimate, String tracking,
                                           int landmarks, double fps, String error, ImageConverter.Preview pixels,
                                           FrameSource.FrameTime timing, long published, VisionStatus vision,
                                           PhoneSampling.Sample phone, Point2D iris, boolean subjectChanged) {
        if (!active || stopRequested) {
            return 0;
        }
        var input = new DistractionTracker.Input(iris, phone.confidence(), phone.available(), phone.fresh(),
                GazeTracker.Action.NONE, vision);
        var profile = source.isVideo() ? null : matchingCalibration(vision.active(), vision.version());
        if (!source.isVideo() && profile == null) {
            profile = new CalibrationProfile(vision.active(), vision.version(), null, null, null, null);
        }
        boolean calibrating = calibrationActive();
        Step accepted = null;
        Progress eyeProgress = null;
        if (calibrating) {
            var original = profile;
            var features = vision.features();
            double raw = features.mouthConfidence() >= .70 || vision.active() == VisionSettings.Provider.LEGACY
                    ? features.rawMouth() : Double.NaN;
            var updated = calibrationWizard.observe(original, eyes, raw, estimate, iris, vision.quality(),
                    timing.receivedNanos(), timing.reliable(), subjectChanged,
                    control.profile().effective().maximumObservationGapMillis(), poseControl.settings(), distractionSettings);
            if (updated != original) {
                accepted = calibrationWizard.status().step();
                if (accepted == Step.EYES) {
                    automaticEyes = true;
                    eyeProgress = new Progress(CalibrationService.State.SUCCEEDED, 1, calibrationWizard.eyeSamples(),
                            updated.eyes().baseline(), "Calibration successful.");
                }
                if (accepted == Step.MOUTH) automaticMouth = true;
                profile = updated;
                calibrations.put(updated.provider(), updated);
                persistCalibrations();
            }
        }
        var eyeProfile = effectiveEyeProfile(profile);
        var mouthSettings = effectiveMouthSettings(vision.active(), profile);
        var nextControl = new Control(eyeProfile, control.fatigue(), Action.APPLY);
        if (appliedControl == null) pipeline = newPipeline(eyeProfile, mouthSettings, profile);
        if (!nextControl.equals(appliedControl)) appliedControl = nextControl;
        boolean paused = calibrating || calibrationBoundary;
        var observation = pipeline.observe(appliedControl, poseControl, assessmentSettings, assessmentRevision,
                false, eyes, mar, estimate, timing, fps, published, performance != null, input,
                distractionSettings, mouthSettings, resetMouth || subjectChanged, profile, paused, accepted, eyeProgress);
        resetMouth = false;
        calibrationBoundary = false;
        var reading = observation.eyes();
        if (!paused && timing.reliable() && landmarks > 0 && observation.pose().estimate().isEmpty()) {
            tracking += estimate == null ? " · pose solve unavailable"
                    : estimate.normalizedError() > observation.pose().settings().maximumReprojectionError()
                    ? " · pose fit rejected" : " · pose timing unavailable";
        }
        latest.set(new Snapshot(State.RUNNING, tracking, landmarks, fps, error, pixels, timing.receivedNanos(),
                reading.detection(), source, reading.profile(), eyeProgress == null ? reading.calibration() : eyeProgress,
                observation.pose(),
                observation.assessment(), paused ? vision : vision.withPoseAvailable(observation.pose().estimate().isPresent()),
                observation.distraction()));
        return observation.assessmentNanos();
    }

    private void runSession() {
        synchronized (this) {
            worker = Thread.currentThread();
        }
        String failure = null;
        try {
            if (!stopping()) {
                session.run(this::stopping, this::publish);
            }
        } catch (InterruptedException e) {
            failure = "Monitoring was interrupted. Restart monitoring to try again.";
        } catch (IOException e) {
            failure = e.getMessage();
            LOG.log(System.Logger.Level.DEBUG, failure, e);
        } catch (LinkageError e) {
            failure = "Could not load OpenCV native libraries. Check the JDK and OS architecture.";
            LOG.log(System.Logger.Level.WARNING, failure, e);
        } catch (RuntimeException e) {
            failure = "Monitoring failed. See the terminal for details.";
            LOG.log(System.Logger.Level.WARNING, failure, e);
        } finally {
            synchronized (this) {
                if (!stopRequested && failure == null && Thread.currentThread().isInterrupted()) {
                    failure = "Monitoring was interrupted. Restart monitoring to try again.";
                }
                boolean failed = !stopRequested && failure != null;
                var completion = failed ? SessionRecord.Completion.FAILED
                        : source.isVideo() && !stopRequested ? SessionRecord.Completion.END_OF_VIDEO
                        : SessionRecord.Completion.STOPPED;
                latestRecord = pipeline.finish(stopRequested ? stopTime : System.nanoTime(), completion);
                if (!failed) {
                    completedRecord = latestRecord;
                    try {
                        completionListener.accept(completedRecord);
                    } catch (RuntimeException e) {
                        LOG.log(System.Logger.Level.WARNING, "Session completion listener failed.", e);
                    }
                }
                cancelCalibration();
                State terminal = failed ? State.FAILED : source.isVideo() && !stopRequested ? State.COMPLETED : State.IDLE;
                latest.set(lifecycleSnapshot(terminal, failed ? failure : ""));
                pipeline = null;
                worker = null;
                active = false;
                idle.complete(null);
            }
        }
    }

    private void monitor(Path modelDirectory, BooleanSupplier stopping)
            throws IOException, InterruptedException {
        var settings = visionSettings;
        boolean modernInstalled = modelPresent(ModelLoader.Model.YUNET) && modelPresent(ModelLoader.Model.FACE_MESH);
        boolean phoneInstalled = modelPresent(ModelLoader.Model.PHONE);
        var selection = VisionProvider.select(settings.provider(), () -> new ModernVisionProvider(
                ModelLoader.verify(modelDirectory, ModelLoader.Model.YUNET),
                ModelLoader.verify(modelDirectory, ModelLoader.Model.FACE_MESH), settings.lighting()),
                () -> new LegacyVisionProvider(ModelLoader.verify(modelDirectory, ModelLoader.Model.FACE),
                        ModelLoader.verify(modelDirectory, ModelLoader.Model.LANDMARKS)));
        try (var provider = selection.active()) {
            PhoneDetector candidate = null;
            String detail = selection.detail();
            if (settings.detectPhones() && !stopping.getAsBoolean()) {
                try {
                    candidate = new PhoneDetector(ModelLoader.verify(modelDirectory, ModelLoader.Model.PHONE));
                } catch (IOException | RuntimeException | LinkageError unavailable) {
                    detail += " · Phone model unavailable: " + unavailable.getMessage();
                }
            }
            try (var phone = candidate) {
                if (!stopping.getAsBoolean()) {
                    var info = new VisionStatus(provider.provider(), provider.version(), detail, modernInstalled,
                            phoneInstalled, phone != null, Double.NaN, 0, 0);
                    processFrames(source.isVideo() ? new VideoFileSource(source.path(), paceVideo) : new WebcamSource(),
                            provider, phone, settings, info, stopping);
                }
            }
        }
    }

    private void processFrames(FrameSource source, VisionProvider provider, PhoneDetector phoneDetector,
                               VisionSettings settings, VisionStatus info, BooleanSupplier stopping) throws IOException, InterruptedException {
        try (source;
             var annotator = new FrameAnnotator();
             var poseEstimator = new HeadPoseEstimator();
             var frame = new Mat();
             var bgra = new Mat();
             var faces = new RectVector()) {
            if (stopping.getAsBoolean()) {
                return;
            }
            source.open();
            long fpsWindowStart = System.nanoTime();
            int framesInWindow = 0;
            double fps = 0;
            var phoneSampling = new PhoneSampling(settings.phoneIntervalMillis());
            var continuity = new FaceContinuity();
            var mouthFilter = new TimedSmoother(160, 45, .055);
            var leftFilter = new TimedSmoother(125, 22, .02);
            var rightFilter = new TimedSmoother(125, 22, .02);
            boolean modern = provider.provider() == VisionSettings.Provider.MODERN;
            int previousWidth = 0;
            int previousHeight = 0;
            long observationGap = TimeUnit.MILLISECONDS.toNanos(latest.get().detection().settings().maximumObservationGapMillis());

            while (!stopping.getAsBoolean()) {
                FrameSource.FrameTime timing = source.read(frame);
                if (timing == null || stopping.getAsBoolean()) {
                    break;
                }
                long frameStart = clock();
                long faceNanos = 0;
                long landmarkNanos = 0;
                long poseNanos = 0;
                String tracking = "Unavailable";
                String error = "";
                List<LandmarkDetector.Landmark> landmarks = List.of();
                List<LandmarkDetector.Landmark> dense = List.of();
                double quality = Double.NaN;
                var diagnostics = VisionProvider.Diagnostics.EMPTY;
                int width = frame.cols();
                int height = frame.rows();
                boolean subjectChanged = previousWidth > 0 && (width != previousWidth || height != previousHeight);
                previousWidth = width;
                previousHeight = height;

                faces.resize(0);
                try {
                    if (!timing.reliable() || subjectChanged) provider.reset();
                    var observation = provider.observe(frame, faces, timing.observationNanos());
                    if (!timing.reliable()) provider.reset();
                    faceNanos = observation.detectionNanos();
                    landmarkNanos = observation.landmarkNanos();
                    landmarks = observation.mapped();
                    dense = observation.dense();
                    quality = observation.quality();
                    diagnostics = observation.diagnostics();
                    subjectChanged = subjectChanged || diagnostics.subjectChanged() || faces.size() > 1;
                    tracking = faces.empty() ? "Unavailable · no face" : faces.size() > 1
                            ? "Unavailable · multiple faces" : landmarks.isEmpty()
                            ? "One face · landmarks unavailable" : "One face · tracking";
                    if (diagnostics.recovering()) tracking = "Reacquiring · features unavailable";
                } catch (RuntimeException e) {
                    error = "Face or landmark processing failed for the current frame.";
                    LOG.log(System.Logger.Level.DEBUG, error, e);
                    tracking = "Unavailable · processing error";
                    faces.resize(0);
                    provider.reset();
                    subjectChanged = true;
                }

                FaceContinuity.Box candidate = null;
                if (timing.reliable() && !landmarks.isEmpty() && faces.size() == 1) {
                    try (var box = faces.get(0)) {
                        candidate = new FaceContinuity.Box(box.x() + box.width() / 2.0,
                                box.y() + box.height() / 2.0, Math.sqrt((double) box.width() * box.height()));
                    }
                }
                if ((!continuity.observe(candidate, timing.observationNanos(), observationGap) && candidate != null)
                        || subjectChanged && candidate != null) {
                    landmarks = List.of();
                    dense = List.of();
                    quality = Double.NaN;
                    tracking = "One face · reacquiring";
                    subjectChanged = true;
                }

                PhoneSampling.Sample phone;
                try {
                    phone = phoneSampling.observe(timing.observationNanos(), timing.reliable(), observationGap,
                            phoneDetector == null ? null : () -> phoneDetector.detect(frame, settings.phoneConfidence()));
                } catch (RuntimeException e) {
                    LOG.log(System.Logger.Level.DEBUG, "Phone inference unavailable for this frame", e);
                    phone = PhoneSampling.Sample.unavailable();
                }
                var eyes = timing.reliable() ? measureEyes(landmarks, timing.observationNanos(), modern)
                        : EyeMetrics.unavailable(timing.observationNanos());
                if (modern) {
                    double left = leftFilter.observe(eyes.leftEAR(), timing.observationNanos());
                    double right = rightFilter.observe(eyes.rightEAR(), timing.observationNanos());
                    eyes = new EyeMetrics(left, right, eyes.trackingValid(), timing.observationNanos());
                }
                var iris = eyes.trackingValid() ? FaceMeshGeometry.irisOffsets(dense).orElse(null) : null;
                var mouth = modern && timing.reliable() ? MeshMouth.measure(dense) : MeshMouth.Reading.UNAVAILABLE;
                double rawMar = modern ? mouth.opening()
                        : timing.reliable() ? measureMouth(landmarks) : Double.NaN;
                double mouthConfidence = modern && Double.isFinite(rawMar) ? quality * mouth.geometry() : Double.NaN;
                boolean validMouth = Double.isFinite(rawMar) && (!modern || mouthConfidence >= .70);
                double mar = mouthFilter.observe(validMouth ? rawMar : Double.NaN, timing.observationNanos());
                long imageStart = clock();
                annotator.draw(frame, faces, landmarks, landmarkOverlay, mouthOverlay && !modern && validMouth,
                        eyes.leftValid(), eyes.rightValid());
                if (modern && mouthOverlay && validMouth) annotator.drawLips(frame, dense, timing.observationNanos());
                else annotator.resetLips();
                if (settings.trackingDebug()) annotator.drawCrop(frame, diagnostics.crop());
                annotator.drawExtras(frame, dense, settings.denseOverlay(), settings.irisOverlay() && iris != null,
                        settings.phoneOverlay() ? phone.boxes() : List.of());
                var pixels = ImageConverter.copy(frame, bgra);
                long imageNanos = clock() - imageStart;
                framesInWindow++;
                long now = System.nanoTime();
                long elapsed = now - fpsWindowStart;
                if (elapsed >= Duration.ofMillis(500).toNanos()) {
                    fps = framesInWindow * 1_000_000_000.0 / elapsed;
                    fpsWindowStart = now;
                    framesInWindow = 0;
                }
                if (!timing.reliable() && error.isEmpty()) {
                    error = "Video frame timing was estimated. Fatigue measurements are unavailable for this frame.";
                }
                HeadPoseEstimate pose = null;
                if (timing.reliable() && !landmarks.isEmpty()) {
                    try {
                        long phase = clock();
                        pose = modern ? poseEstimator.estimateMesh(dense, frame.cols(), frame.rows())
                                : poseEstimator.estimate(landmarks, frame.cols(), frame.rows());
                        poseNanos = clock() - phase;
                    } catch (RuntimeException e) {
                        LOG.log(System.Logger.Level.DEBUG, "Head pose unavailable for this frame.", e);
                    }
                }
                var features = new VisionStatus.Features(timing.reliable() && !landmarks.isEmpty(), eyes.leftValid(),
                        eyes.rightValid(), mouthConfidence, pose != null, iris != null, rawMar,
                        diagnostics.detectorConfidence(), diagnostics.presence(),
                        trackingRejection(error, diagnostics, faces.size(), rawMar, validMouth));
                var vision = new VisionStatus(info.active(), info.version(), info.detail(), info.modernInstalled(),
                        info.phoneInstalled(), info.phoneReady(), quality, faceNanos + landmarkNanos, phone.inferenceNanos(),
                        features);
                long assessmentNanos = publishFrame(eyes, mar, pose, tracking, dense.isEmpty() ? landmarks.size() : dense.size(),
                        fps, error, pixels, timing, System.nanoTime(), vision, phone, iris, subjectChanged);
                if (performance != null) {
                    performance.accept(new FramePerformance(frame.cols(), frame.rows(), timing.observationNanos(),
                            clock() - frameStart, faceNanos, landmarkNanos, poseNanos,
                            assessmentNanos, imageNanos, !landmarks.isEmpty(), phone.inferenceNanos()));
                }
            }
        }
    }

    private static String trackingRejection(String error, VisionProvider.Diagnostics diagnostics, long faces,
                                            double rawMar, boolean validMouth) {
        if (!error.isEmpty()) return error;
        if (!diagnostics.reason().isEmpty()) return diagnostics.reason();
        if (faces > 1) return "Multiple faces";
        if (faces == 0) return "No detectable face";
        if (!Double.isFinite(rawMar)) return "Mouth geometry unavailable";
        return validMouth ? "" : "Low mouth confidence";
    }

    private long clock() {
        return performance == null ? 0 : System.nanoTime();
    }

    static EyeMetrics measureEyes(List<LandmarkDetector.Landmark> landmarks, long timestamp) {
        return measureEyes(landmarks, timestamp, false);
    }

    private static EyeMetrics measureEyes(List<LandmarkDetector.Landmark> landmarks, long timestamp, boolean modern) {
        if (landmarks.size() != LandmarkDetector.LANDMARK_COUNT) {
            return EyeMetrics.unavailable(timestamp);
        }
        var left = contour(landmarks, LandmarkDetector.SECOND_EYE_START, LandmarkDetector.EYE_POINT_COUNT);
        var right = contour(landmarks, LandmarkDetector.FIRST_EYE_START, LandmarkDetector.EYE_POINT_COUNT);
        double leftWidth = eyeWidth(left);
        double rightWidth = eyeWidth(right);
        double greater = Math.max(leftWidth, rightWidth);
        double minimum = modern ? Math.max(5, .50 * greater) : 1;
        return new EyeMetrics(leftWidth >= minimum ? EyeAspectRatio.calculate(left) : Double.NaN,
                rightWidth >= minimum ? EyeAspectRatio.calculate(right) : Double.NaN, true, timestamp);
    }

    static double measureMouth(List<LandmarkDetector.Landmark> landmarks) {
        return landmarks.size() == LandmarkDetector.LANDMARK_COUNT
                ? MouthAspectRatio.calculate(contour(landmarks, MouthAspectRatio.FIRST_INDEX,
                        MouthAspectRatio.POINT_COUNT)) : Double.NaN;
    }

    private static double eyeWidth(Point2D[] points) {
        return points[0] != null && points[3] != null ? points[0].distanceTo(points[3]) : 0;
    }

    private static Point2D[] contour(List<LandmarkDetector.Landmark> landmarks, int start, int count) {
        var points = new Point2D[count];
        for (int i = 0; i < points.length; i++) {
            var landmark = landmarks.get(start + i);
            if (landmark != null) {
                points[i] = new Point2D(landmark.x(), landmark.y());
            }
        }
        return points;
    }

    /** Completes after the worker has released the source and queued the completed record. */
    public synchronized CompletableFuture<Void> whenIdle() {
        return idle.copy();
    }

    @Override
    public synchronized void close() {
        if (closed) {
            return;
        }
        closed = true;
        stop();
        executor.shutdown();
        if (calibrationWriter != null) calibrationWriter.shutdown();
        if (active) {
            // Give the worker a bounded cleanup window without blocking JavaFX on a native camera call.
            Thread.ofPlatform().daemon(false).name("driveralert-shutdown").start(() -> {
                try {
                    executor.awaitTermination(3, TimeUnit.SECONDS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            });
        }
    }
}
