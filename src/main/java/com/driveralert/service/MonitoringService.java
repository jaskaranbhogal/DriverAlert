package com.driveralert.service;

import com.driveralert.capture.FrameSource;
import com.driveralert.capture.WebcamSource;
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
    public enum State { IDLE, STARTING, RUNNING, STOPPING, FAILED }

    public record Snapshot(
            State state, String tracking, int landmarks, double fps, String error,
            ImageConverter.Preview preview, long timestampNanos) {

        public boolean isStale(long now) {
            long elapsed = now - timestampNanos;
            return switch (state) {
                case RUNNING, STOPPING -> elapsed >= Duration.ofSeconds(3).toNanos();
                case STARTING -> elapsed >= Duration.ofSeconds(20).toNanos();
                default -> false;
            };
        }

        private static Snapshot status(State state, String error) {
            return new Snapshot(state, "Unavailable", 0, 0, error, null, System.nanoTime());
        }
    }

    @FunctionalInterface
    interface Session {
        void run(BooleanSupplier stopping, Consumer<Snapshot> publish) throws IOException, InterruptedException;
    }

    private static final System.Logger LOG = System.getLogger(MonitoringService.class.getName());
    private final AtomicReference<Snapshot> latest = new AtomicReference<>(Snapshot.status(State.IDLE, ""));
    private final ExecutorService executor = Executors.newSingleThreadExecutor(task -> {
        Thread worker = new Thread(task, "driveralert-monitoring");
        worker.setDaemon(true);
        return worker;
    });
    private final Session session;
    private volatile boolean landmarkOverlay = true;

    // Access these lifecycle fields only under this service's monitor.
    private boolean active;
    private boolean stopRequested;
    private boolean closed;
    private Thread worker;

    public MonitoringService(Path modelDirectory) {
        Objects.requireNonNull(modelDirectory, "Model directory is required");
        session = (stopping, publish) -> monitor(modelDirectory, stopping, publish);
    }

    MonitoringService(Session session) {
        this.session = Objects.requireNonNull(session);
    }

    public synchronized boolean start() {
        if (closed || active) {
            return false;
        }
        active = true;
        stopRequested = false;
        latest.set(Snapshot.status(State.STARTING, ""));
        executor.execute(this::runSession);
        return true;
    }

    public synchronized void stop() {
        if (active && !stopRequested) {
            stopRequested = true;
            latest.set(Snapshot.status(State.STOPPING, ""));
            if (worker != null) {
                worker.interrupt();
            }
        }
    }

    public Snapshot latest() {
        return latest.get();
    }

    public void setLandmarkOverlay(boolean visible) {
        landmarkOverlay = visible;
    }

    private synchronized boolean stopping() {
        return stopRequested || Thread.currentThread().isInterrupted();
    }

    private synchronized void publish(Snapshot snapshot) {
        if (!stopRequested) {
            latest.set(snapshot);
        }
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
                latest.set(!stopRequested && failure != null
                        ? Snapshot.status(State.FAILED, failure) : Snapshot.status(State.IDLE, ""));
                worker = null;
                active = false;
            }
        }
    }

    private void monitor(Path modelDirectory, BooleanSupplier stopping, Consumer<Snapshot> publish)
            throws IOException {
        Path faceModel = ModelLoader.verify(modelDirectory, ModelLoader.Model.FACE);
        Path landmarkModel = ModelLoader.verify(modelDirectory, ModelLoader.Model.LANDMARKS);
        if (stopping.getAsBoolean()) {
            return;
        }
        try (var faceDetector = new FaceDetector(faceModel);
             var landmarkDetector = new LandmarkDetector(landmarkModel)) {
            if (!stopping.getAsBoolean()) {
                processFrames(new WebcamSource(), faceDetector, landmarkDetector, stopping, publish);
            }
        }
    }

    private void processFrames(FrameSource source, FaceDetector faceDetector, LandmarkDetector landmarkDetector,
                               BooleanSupplier stopping, Consumer<Snapshot> publish) throws IOException {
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
            long fpsWindowStart = System.nanoTime();
            int framesInWindow = 0;
            double fps = 0;

            while (!stopping.getAsBoolean()) {
                long captured = source.read(frame);
                if (stopping.getAsBoolean()) {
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
                annotator.draw(preview, faces, landmarkOverlay ? landmarks : List.of());
                var pixels = ImageConverter.copy(preview, bgra);
                framesInWindow++;
                long now = System.nanoTime();
                long elapsed = now - fpsWindowStart;
                if (elapsed >= Duration.ofMillis(500).toNanos()) {
                    fps = framesInWindow * 1_000_000_000.0 / elapsed;
                    fpsWindowStart = now;
                    framesInWindow = 0;
                }
                publish.accept(new Snapshot(State.RUNNING, tracking, landmarks.size(), fps, error, pixels, captured));
            }
        }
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
