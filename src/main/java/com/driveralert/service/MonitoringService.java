package com.driveralert.service;

import com.driveralert.capture.FrameSource;
import com.driveralert.capture.InputSource;
import com.driveralert.capture.VideoFileSource;
import com.driveralert.capture.WebcamSource;
import com.driveralert.detection.CalibrationService;
import com.driveralert.detection.CalibrationService.Progress;
import com.driveralert.detection.EyeAspectRatio;
import com.driveralert.detection.MouthAspectRatio;
import com.driveralert.model.DetectionProfile;
import com.driveralert.model.DriverStatus;
import com.driveralert.model.EyeMetrics;
import com.driveralert.model.FatigueMetrics;
import com.driveralert.model.FatigueSettings;
import com.driveralert.model.MonitoringResult;
import com.driveralert.model.MonitoringSettings;
import com.driveralert.model.Point2D;
import com.driveralert.model.SessionSummary;
import com.driveralert.service.SessionAnalysis.Action;
import com.driveralert.service.SessionAnalysis.Control;
import com.driveralert.util.ImageConverter;
import com.driveralert.util.ModelLoader;
import com.driveralert.vision.FaceDetector;
import com.driveralert.vision.FrameAnnotator;
import com.driveralert.vision.LandmarkDetector;
import java.io.IOException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Objects;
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
            InputSource source, DetectionProfile profile, Progress calibration) {

        public Snapshot(State state, String tracking, int landmarks, double fps, String error,
                        ImageConverter.Preview preview, long timestampNanos, MonitoringResult detection) {
            this(state, tracking, landmarks, fps, error, preview, timestampNanos, detection,
                    InputSource.webcam(), DetectionProfile.defaults(), Progress.idle());
        }

        public Snapshot {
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

        private static Snapshot status(State state, String error, InputSource source, DetectionProfile profile,
                                       FatigueSettings fatigue) {
            long now = System.nanoTime();
            return new Snapshot(state, "Unavailable", 0, 0, error, null, now,
                    withoutDetection(state, now, 0, profile.effective()).withFatigue(FatigueMetrics.empty(fatigue)),
                    source, profile, Progress.idle());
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
    private SessionStatistics statistics;
    private long stopTime;
    private volatile SessionSummary completedSummary;
    private final ExecutorService executor = Executors.newSingleThreadExecutor(task -> {
        Thread worker = new Thread(task, "driveralert-monitoring");
        worker.setDaemon(true);
        return worker;
    });
    private final Session session;
    private volatile boolean landmarkOverlay = true;
    private volatile boolean mouthOverlay;

    // Access these lifecycle fields only under this service's monitor.
    private boolean active;
    private boolean stopRequested;
    private boolean closed;
    private Thread worker;

    public MonitoringService(Path modelDirectory) {
        this(modelDirectory, MonitoringSettings.defaults());
    }

    public MonitoringService(Path modelDirectory, MonitoringSettings settings) {
        Objects.requireNonNull(modelDirectory, "Model directory is required");
        control = new Control(new DetectionProfile(DetectionProfile.Mode.DEFAULT, settings, 0, Double.NaN), Action.APPLY);
        latest = new AtomicReference<>(Snapshot.status(State.IDLE, "", source, control.profile(), control.fatigue()));
        session = (stopping, ignored) -> monitor(modelDirectory, stopping);
    }

    MonitoringService(Session session) {
        control = new Control(DetectionProfile.defaults(), Action.APPLY);
        latest = new AtomicReference<>(Snapshot.status(State.IDLE, "", source, control.profile(), control.fatigue()));
        this.session = Objects.requireNonNull(session);
    }

    public synchronized boolean start() {
        if (closed || active) {
            return false;
        }
        active = true;
        stopRequested = false;
        control = new Control(control.profile(), control.fatigue(), Action.APPLY);
        statistics = new SessionStatistics(source.type(), System.nanoTime(), control.profile());
        latest.set(Snapshot.status(State.STARTING, "", source, control.profile(), control.fatigue()));
        executor.execute(this::runSession);
        return true;
    }

    public synchronized void stop() {
        if (active && !stopRequested) {
            stopRequested = true;
            stopTime = System.nanoTime();
            latest.set(Snapshot.status(State.STOPPING, "", source, control.profile(), control.fatigue()));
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
        latest.set(Snapshot.status(State.IDLE, "", source, control.profile(), control.fatigue()));
        return true;
    }

    public synchronized void configure(DetectionProfile profile) {
        configure(profile, control.fatigue());
    }

    public synchronized void configure(DetectionProfile profile, FatigueSettings fatigue) {
        if (closed || stopRequested && active) {
            return;
        }
        changeControl(new Control(Objects.requireNonNull(profile), Objects.requireNonNull(fatigue), Action.APPLY), Progress.idle(),
                DriverStatus.TRACKING_LOST);
    }

    public synchronized boolean calibrate() {
        var snapshot = latest.get();
        if (closed || stopRequested || source.isVideo() || snapshot.state() != State.RUNNING
                || snapshot.calibration().state() == CalibrationService.State.COLLECTING) {
            return false;
        }
        changeControl(new Control(control.profile(), control.fatigue(), Action.CALIBRATE), Progress.collecting(),
                DriverStatus.CALIBRATING);
        return true;
    }

    public synchronized void cancelCalibration() {
        if (latest.get().calibration().state() == CalibrationService.State.COLLECTING) {
            changeControl(new Control(control.profile(), control.fatigue(), Action.CANCEL), Progress.canceled(), DriverStatus.TRACKING_LOST);
        }
    }

    private void changeControl(Control next, Progress calibration, DriverStatus status) {
        control = next;
        var before = latest.get();
        if (before.state() == State.RUNNING) {
            var previous = before.detection();
            var fatigue = previous.fatigue().withoutObservation(next.fatigue());
            boolean onlyFatigue = next.action() == Action.APPLY && next.profile().equals(before.profile())
                    && !next.fatigue().equals(previous.fatigue().settings())
                    && before.calibration().state() != CalibrationService.State.COLLECTING;
            var detection = onlyFatigue ? previous.withFatigue(fatigue)
                    : new MonitoringResult(status, EyeMetrics.unavailable(previous.eyeMetrics().timestampNanos()),
                            0, previous.blinkCount(), previous.warningCount(), before.fps(),
                            next.profile().effective(), fatigue);
            latest.set(new Snapshot(before.state(), before.tracking(), before.landmarks(), before.fps(),
                    before.error(), before.preview(), before.timestampNanos(), detection, source, next.profile(),
                    calibration));
        } else {
            latest.set(Snapshot.status(before.state(), before.error(), source, next.profile(), next.fatigue()));
        }
    }

    public SessionSummary completedSummary() {
        return completedSummary;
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

    private synchronized void publishFrame(SessionAnalysis analysis, EyeMetrics eyes, double mar, String tracking,
                                           int landmarks, double fps, String error, ImageConverter.Preview pixels,
                                           FrameSource.FrameTime timing, long published) {
        if (stopRequested) {
            return;
        }
        var reading = analysis.observe(control, eyes, mar, timing.reliable(), fps, timing.receivedNanos());
        if (!reading.profile().equals(control.profile())) {
            control = new Control(reading.profile(), control.fatigue(), Action.APPLY);
        }
        statistics.observe(eyes, reading.detection(), published, reading.profile(), timing.reliable());
        statistics.observeFatigue(reading.fatigue());
        latest.set(new Snapshot(State.RUNNING, tracking, landmarks, fps, error, pixels, timing.receivedNanos(),
                reading.detection(), source, reading.profile(), reading.calibration()));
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
                if (!failed) {
                    completedSummary = statistics.finish(stopRequested ? stopTime : System.nanoTime());
                }
                State terminal = failed ? State.FAILED : source.isVideo() && !stopRequested ? State.COMPLETED : State.IDLE;
                latest.set(Snapshot.status(terminal, failed ? failure : "", source, control.profile(), control.fatigue()));
                statistics = null;
                worker = null;
                active = false;
            }
        }
    }

    private void monitor(Path modelDirectory, BooleanSupplier stopping)
            throws IOException, InterruptedException {
        Path faceModel = ModelLoader.verify(modelDirectory, ModelLoader.Model.FACE);
        Path landmarkModel = ModelLoader.verify(modelDirectory, ModelLoader.Model.LANDMARKS);
        if (stopping.getAsBoolean()) {
            return;
        }
        try (var faceDetector = new FaceDetector(faceModel);
             var landmarkDetector = new LandmarkDetector(landmarkModel)) {
            if (!stopping.getAsBoolean()) {
                processFrames(source.isVideo() ? new VideoFileSource(source.path()) : new WebcamSource(),
                        faceDetector, landmarkDetector, stopping);
            }
        }
    }

    private void processFrames(FrameSource source, FaceDetector faceDetector, LandmarkDetector landmarkDetector,
                               BooleanSupplier stopping) throws IOException, InterruptedException {
        try (source;
             var annotator = new FrameAnnotator();
             var frame = new Mat();
             var gray = new Mat();
             var preview = new Mat();
             var bgra = new Mat();
             var faces = new RectVector()) {
            if (stopping.getAsBoolean()) {
                return;
            }
            source.open();
            var initial = latest.get();
            var analysis = new SessionAnalysis(initial.profile(), initial.detection().fatigue().settings());
            long fpsWindowStart = System.nanoTime();
            int framesInWindow = 0;
            double fps = 0;

            while (!stopping.getAsBoolean()) {
                FrameSource.FrameTime timing = source.read(frame);
                if (timing == null || stopping.getAsBoolean()) {
                    break;
                }
                String tracking = "Unavailable";
                String error = "";
                List<LandmarkDetector.Landmark> landmarks = List.of();

                faces.resize(0);
                try {
                    faceDetector.detect(frame, gray, faces);
                    if (faces.size() == 1) {
                        tracking = "One face · landmarks unavailable";
                        landmarks = landmarkDetector.fit(frame, faces);
                        if (!landmarks.isEmpty()) {
                            tracking = "One face · tracking";
                        }
                    } else {
                        tracking = faces.empty() ? "Unavailable · no face" : "Unavailable · multiple faces";
                    }
                } catch (RuntimeException e) {
                    error = "Face or landmark processing failed for the current frame.";
                    LOG.log(System.Logger.Level.DEBUG, error, e);
                    tracking = "Unavailable · processing error";
                    faces.resize(0);
                }

                frame.copyTo(preview);
                annotator.draw(preview, faces, landmarks, landmarkOverlay, mouthOverlay);
                var pixels = ImageConverter.copy(preview, bgra);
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
                var eyes = timing.reliable() ? measureEyes(landmarks, timing.observationNanos())
                        : EyeMetrics.unavailable(timing.observationNanos());
                double mar = timing.reliable() ? measureMouth(landmarks) : Double.NaN;
                publishFrame(analysis, eyes, mar, tracking, landmarks.size(), fps, error, pixels, timing, now);
            }
        }
    }

    static EyeMetrics measureEyes(List<LandmarkDetector.Landmark> landmarks, long timestamp) {
        if (landmarks.size() != LandmarkDetector.LANDMARK_COUNT) {
            return EyeMetrics.unavailable(timestamp);
        }
        var left = contour(landmarks, LandmarkDetector.SECOND_EYE_START, LandmarkDetector.EYE_POINT_COUNT);
        var right = contour(landmarks, LandmarkDetector.FIRST_EYE_START, LandmarkDetector.EYE_POINT_COUNT);
        return hasEyeWidth(left) && hasEyeWidth(right)
                ? EyeAspectRatio.measure(left, right, timestamp) : EyeMetrics.unavailable(timestamp);
    }

    static double measureMouth(List<LandmarkDetector.Landmark> landmarks) {
        return landmarks.size() == LandmarkDetector.LANDMARK_COUNT
                ? MouthAspectRatio.calculate(contour(landmarks, MouthAspectRatio.FIRST_INDEX,
                        MouthAspectRatio.POINT_COUNT)) : Double.NaN;
    }

    private static boolean hasEyeWidth(Point2D[] points) {
        return points[0] != null && points[3] != null && points[0].distanceTo(points[3]) >= 1;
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

    @Override
    public synchronized void close() {
        if (closed) {
            return;
        }
        closed = true;
        stop();
        executor.shutdown();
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
