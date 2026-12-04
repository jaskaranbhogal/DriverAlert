package com.driveralert.controller;

import com.driveralert.model.MonitoringResult;
import com.driveralert.service.MonitoringService;
import com.driveralert.service.MonitoringService.Snapshot;
import com.driveralert.util.ImageConverter.Preview;
import java.nio.file.Path;
import java.util.Locale;
import javafx.animation.AnimationTimer;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Label;
import javafx.scene.image.ImageView;
import javafx.scene.image.PixelFormat;
import javafx.scene.image.WritableImage;
import javafx.scene.layout.Pane;

public final class DashboardController implements AutoCloseable {
    @FXML private Pane previewPane;
    @FXML private ImageView preview;
    @FXML private Label previewPlaceholder;
    @FXML private Button startButton;
    @FXML private Button stopButton;
    @FXML private CheckBox landmarkOverlay;
    @FXML private Label cameraStatus;
    @FXML private Label faceStatus;
    @FXML private Label landmarkCount;
    @FXML private Label processingFps;
    @FXML private Label errorMessage;
    @FXML private Label detectionStatus;
    @FXML private Label earValues;
    @FXML private Label detectionCounts;

    private final MonitoringService monitoring = new MonitoringService(Path.of("models"));
    private final AnimationTimer timer = new AnimationTimer() {
        @Override
        public void handle(long now) {
            refresh();
        }
    };
    private Snapshot rendered;
    private boolean renderedStale;
    private boolean renderedDetectionStale;

    @FXML
    private void initialize() {
        preview.fitWidthProperty().bind(previewPane.widthProperty());
        preview.fitHeightProperty().bind(previewPane.heightProperty());
        errorMessage.managedProperty().bind(errorMessage.visibleProperty());
        landmarkOverlay.selectedProperty().addListener((observable, previous, selected) ->
                monitoring.setLandmarkOverlay(selected));
        refresh();
        timer.start();
    }

    @FXML
    private void startMonitoring() {
        monitoring.start();
        refresh();
    }

    @FXML
    private void stopMonitoring() {
        monitoring.stop();
        refresh();
    }

    private void refresh() {
        Snapshot snapshot = monitoring.latest();
        long now = System.nanoTime();
        boolean stale = snapshot.isStale(now);
        boolean detectionStale = snapshot.isDetectionStale(now);
        if (snapshot == rendered && stale == renderedStale && detectionStale == renderedDetectionStale) {
            return;
        }
        rendered = snapshot;
        renderedStale = stale;
        renderedDetectionStale = detectionStale;

        cameraStatus.setText(switch (snapshot.state()) {
            case IDLE -> "Disconnected";
            case STARTING -> stale ? "Startup stalled" : "Starting";
            case RUNNING -> stale ? "Frame stream stalled" : "Connected";
            case STOPPING -> "Stopping";
            case FAILED -> "Unavailable";
        });
        faceStatus.setText(stale ? "Unavailable" : snapshot.tracking());
        landmarkCount.setText(Integer.toString(stale ? 0 : snapshot.landmarks()));
        processingFps.setText(stale || snapshot.fps() == 0
                ? "—" : String.format(Locale.ROOT, "%.1f", snapshot.fps()));

        switch (snapshot.state()) {
            case IDLE, FAILED -> {
                startButton.setDisable(false);
                stopButton.setDisable(true);
            }
            case STARTING, RUNNING -> {
                startButton.setDisable(true);
                stopButton.setDisable(false);
            }
            case STOPPING -> {
                startButton.setDisable(true);
                stopButton.setDisable(true);
            }
        }

        String error = stale ? switch (snapshot.state()) {
            case STARTING -> "Startup has stalled. Check for a camera permission prompt or stop monitoring.";
            case STOPPING -> "Waiting for the camera to release. If it stays stalled, close the app.";
            default -> "No recent frames. If the stream stays stalled, stop and restart monitoring.";
        } : snapshot.error();
        errorMessage.setText(error);
        errorMessage.setVisible(!error.isEmpty());
        renderDetection(snapshot.detectionAt(now));
        renderPreview(stale ? null : snapshot.preview());
    }

    private void renderDetection(MonitoringResult detection) {
        detectionStatus.setText(switch (detection.status()) {
            case IDLE -> "Idle";
            case CALIBRATING -> "Calibrating";
            case MONITORING -> "Monitoring";
            case EYES_CLOSED -> "Eyes closed";
            case CAUTION -> "Caution";
            case DROWSINESS_WARNING -> "Drowsiness warning";
            case TRACKING_LOST -> "Tracking lost";
            case ERROR -> "Error";
        });
        var eyes = detection.eyeMetrics();
        earValues.setText(eyes.trackingValid()
                ? String.format(Locale.ROOT, "EAR   Left %.3f   Right %.3f   Average %.3f",
                        eyes.leftEAR(), eyes.rightEAR(), eyes.averageEAR())
                : "EAR   Left —   Right —   Average —");
        detectionCounts.setText(String.format(Locale.ROOT, "Closure %d ms   Blinks %d   Warnings %d",
                detection.eyeClosureMillis(), detection.blinkCount(), detection.warningCount()));
    }

    private void renderPreview(Preview frame) {
        previewPlaceholder.setVisible(frame == null);
        if (frame == null) {
            preview.setImage(null);
            return;
        }
        WritableImage image = (WritableImage) preview.getImage();
        if (image == null || image.getWidth() != frame.width() || image.getHeight() != frame.height()) {
            image = new WritableImage(frame.width(), frame.height());
            preview.setImage(image);
        }
        image.getPixelWriter().setPixels(0, 0, frame.width(), frame.height(),
                PixelFormat.getByteBgraPreInstance(), frame.pixels(), frame.width() * 4);
    }

    @Override
    public void close() {
        timer.stop();
        monitoring.close();
    }
}
