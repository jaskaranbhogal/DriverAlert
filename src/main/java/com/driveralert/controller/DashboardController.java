package com.driveralert.controller;

import com.driveralert.model.DriverStatus;
import com.driveralert.model.MonitoringResult;
import com.driveralert.service.AlertService;
import com.driveralert.service.AlertService.AudioStatus;
import com.driveralert.service.MonitoringService;
import com.driveralert.service.MonitoringService.Snapshot;
import com.driveralert.service.MonitoringService.State;
import com.driveralert.ui.DashboardReadings;
import com.driveralert.ui.DashboardReadings.Status;
import com.driveralert.ui.EarChart;
import com.driveralert.ui.EarHistory;
import com.driveralert.util.ImageConverter.Preview;
import java.nio.file.Path;
import java.util.Locale;
import java.util.concurrent.TimeUnit;
import javafx.animation.AnimationTimer;
import javafx.beans.binding.Bindings;
import javafx.css.PseudoClass;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Label;
import javafx.scene.control.Slider;
import javafx.scene.control.ToggleButton;
import javafx.scene.image.ImageView;
import javafx.scene.image.PixelFormat;
import javafx.scene.image.WritableImage;
import javafx.scene.layout.Pane;

import static com.driveralert.ui.DashboardReadings.UNAVAILABLE;

public final class DashboardController implements AutoCloseable {
    private static final long CHART_INTERVAL = TimeUnit.MILLISECONDS.toNanos(100);

    @FXML private Pane dashboard;
    @FXML private Pane previewPane;
    @FXML private ImageView preview;
    @FXML private Label previewPlaceholder;
    @FXML private Button startButton;
    @FXML private Button stopButton;
    @FXML private ToggleButton settingsButton;
    @FXML private Pane settingsPanel;
    @FXML private CheckBox landmarkOverlay;
    @FXML private CheckBox audibleWarnings;
    @FXML private CheckBox showGraph;
    @FXML private Slider volume;
    @FXML private Label volumeValue;
    @FXML private Label audioNote;
    @FXML private Label headerStatus;
    @FXML private Label cameraStatus;
    @FXML private Pane statusPanel;
    @FXML private Label detectionStatus;
    @FXML private Label statusDetail;
    @FXML private Label faceStatus;
    @FXML private Label landmarkCount;
    @FXML private Label processingFps;
    @FXML private Label errorMessage;
    @FXML private Label averageEar;
    @FXML private Label leftEar;
    @FXML private Label rightEar;
    @FXML private Label blinkCount;
    @FXML private Label closureTime;
    @FXML private Label warningCount;
    @FXML private Label sessionDuration;
    @FXML private Pane graphPanel;
    @FXML private EarChart earChart;
    @FXML private Label closureThreshold;

    private final MonitoringService monitoring = new MonitoringService(Path.of("models"));
    private final AlertService alerts = new AlertService();
    private final DashboardReadings readings = new DashboardReadings();
    private final EarHistory history = new EarHistory();
    private final AnimationTimer timer = new AnimationTimer() {
        @Override
        public void handle(long now) {
            refresh();
        }
    };

    private Snapshot rendered;
    private boolean renderedStale;
    private boolean renderedDetectionStale;
    private Status displayedStatus;
    private DriverStatus alertStatus = DriverStatus.IDLE;
    private AudioStatus audioStatus;
    private long displayedSeconds = Long.MIN_VALUE;
    private Long chartUpdatedAt;
    private Preview shownPreview;

    @FXML
    private void initialize() {
        // Keep the fitted image out of layout so its size does not establish the pane's minimum.
        preview.fitWidthProperty().bind(previewPane.widthProperty());
        preview.fitHeightProperty().bind(previewPane.heightProperty());
        preview.layoutXProperty().bind(Bindings.createDoubleBinding(
                () -> (previewPane.getWidth() - preview.getLayoutBounds().getWidth()) / 2,
                previewPane.widthProperty(), preview.layoutBoundsProperty()));
        preview.layoutYProperty().bind(Bindings.createDoubleBinding(
                () -> (previewPane.getHeight() - preview.getLayoutBounds().getHeight()) / 2,
                previewPane.heightProperty(), preview.layoutBoundsProperty()));
        errorMessage.managedProperty().bind(errorMessage.visibleProperty());
        settingsPanel.visibleProperty().bind(settingsButton.selectedProperty());
        settingsPanel.managedProperty().bind(settingsPanel.visibleProperty());
        var compact = PseudoClass.getPseudoClass("compact");
        dashboard.heightProperty().addListener((observable, previous, height) ->
                dashboard.pseudoClassStateChanged(compact, height.doubleValue() < 650));
        graphPanel.visibleProperty().bind(showGraph.selectedProperty());
        graphPanel.managedProperty().bind(graphPanel.visibleProperty());
        showGraph.selectedProperty().addListener((observable, previous, selected) -> chartUpdatedAt = null);
        landmarkOverlay.selectedProperty().addListener((observable, previous, selected) ->
                monitoring.setLandmarkOverlay(selected));
        audibleWarnings.selectedProperty().addListener((observable, previous, selected) -> {
            updateAudioControls();
            updateAlert();
        });
        volume.valueProperty().addListener((observable, previous, value) -> {
            volumeValue.setText(Math.round(value.doubleValue()) + "%");
            updateAlert();
        });
        volumeValue.setText(Math.round(volume.getValue()) + "%");
        refresh();
        timer.start();
    }

    @FXML
    private void startMonitoring() {
        long requestedAt = System.nanoTime();
        if (monitoring.start()) {
            readings.begin(requestedAt);
            history.clear();
            chartUpdatedAt = null;
        }
        refresh();
    }

    @FXML
    private void stopMonitoring() {
        monitoring.stop();
        refresh();
    }

    private void refresh() {
        render(monitoring.latest(), System.nanoTime());
    }

    private void render(Snapshot snapshot, long now) {
        boolean stale = snapshot.isStale(now);
        boolean detectionStale = snapshot.isDetectionStale(now);
        boolean running = snapshot.state() == State.RUNNING;
        if (snapshot != rendered || stale != renderedStale || detectionStale != renderedDetectionStale) {
            MonitoringResult detection = DashboardReadings.effectiveDetection(snapshot, now);
            if (running) {
                history.observe(detection.eyeMetrics(), detection.settings().maximumObservationGapMillis());
            } else if (rendered == null || snapshot.state() != rendered.state()) {
                history.clear();
                chartUpdatedAt = null;
            }
            renderSnapshot(snapshot, detection, stale, detectionStale);
            rendered = snapshot;
            renderedStale = stale;
            renderedDetectionStale = detectionStale;
        }

        long seconds = readings.seconds(snapshot.state(), now);
        if (seconds != displayedSeconds) {
            sessionDuration.setText(DashboardReadings.duration(seconds));
            displayedSeconds = seconds;
        }

        if (chartUpdatedAt == null || running && now - chartUpdatedAt >= CHART_INTERVAL) {
            history.expire(now);
            if (showGraph.isSelected()) {
                earChart.update(history, now, snapshot.detection().settings().closureThreshold());
            }
            chartUpdatedAt = now;
        }
        if (alerts.audioStatus() != audioStatus) {
            audioStatus = alerts.audioStatus();
            updateAudioControls();
        }
    }

    private void renderSnapshot(Snapshot snapshot, MonitoringResult detection, boolean stale, boolean detectionStale) {
        State state = snapshot.state();
        boolean running = state == State.RUNNING;
        boolean live = running && !stale && !detectionStale;

        cameraStatus.setText(switch (state) {
            case IDLE -> "Disconnected";
            case STARTING -> stale ? "Startup stalled" : "Starting";
            case RUNNING -> stale ? "Stream stalled" : "Connected";
            case STOPPING -> stale ? "Release stalled" : "Stopping";
            case FAILED -> "Unavailable";
        });
        startButton.setDisable(state != State.IDLE && state != State.FAILED);
        stopButton.setDisable(state != State.STARTING && !running);
        faceStatus.setText(live ? snapshot.tracking() : "Tracking unavailable");
        landmarkCount.setText(live ? snapshot.landmarks() + " landmarks" : UNAVAILABLE + " landmarks");
        processingFps.setText(DashboardReadings.fps(live, snapshot.fps()));

        Status status = DashboardReadings.status(state, detection.status(), stale);
        if (status != displayedStatus) {
            if (displayedStatus != null) {
                statusPanel.getStyleClass().remove(displayedStatus.style);
                headerStatus.getStyleClass().remove(displayedStatus.style);
            }
            statusPanel.getStyleClass().add(status.style);
            headerStatus.getStyleClass().add(status.style);
            detectionStatus.setText(status.title);
            statusDetail.setText(status.detail);
            headerStatus.setText(status == Status.WARNING ? "Warning" : status.title);
            displayedStatus = status;
        }

        alertStatus = running ? detection.status() : DriverStatus.IDLE;
        updateAlert();

        var eyes = detection.eyeMetrics();
        boolean measured = live && eyes.trackingValid();
        averageEar.setText(DashboardReadings.ear(measured, eyes.averageEAR()));
        leftEar.setText(DashboardReadings.ear(measured, eyes.leftEAR()));
        rightEar.setText(DashboardReadings.ear(measured, eyes.rightEAR()));
        closureTime.setText(measured ? detection.eyeClosureMillis() + " ms" : UNAVAILABLE);
        blinkCount.setText(running ? Integer.toString(detection.blinkCount()) : UNAVAILABLE);
        warningCount.setText(running ? Integer.toString(detection.warningCount()) : UNAVAILABLE);
        closureThreshold.setText(String.format(Locale.ROOT, "Closure %.3f", detection.settings().closureThreshold()));

        String error = stale ? switch (state) {
            case STARTING -> "Camera startup stalled. Check for a camera permission prompt or stop monitoring.";
            case STOPPING -> "Camera release stalled. Close DriverAlert if the camera does not disconnect.";
            default -> "The camera stopped delivering frames. Stop and restart monitoring to reconnect.";
        } : snapshot.error();
        errorMessage.setText(error);
        errorMessage.setVisible(!error.isEmpty());
        previewPlaceholder.setText(switch (state) {
            case IDLE -> "Camera is off";
            case STARTING -> "Opening camera…";
            case STOPPING -> "Releasing camera…";
            case FAILED -> "Camera unavailable";
            case RUNNING -> "Waiting for camera frames";
        });
        renderPreview(stale ? null : snapshot.preview());
    }

    private void renderPreview(Preview frame) {
        if (frame == shownPreview) {
            return;
        }
        shownPreview = frame;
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

    private void updateAlert() {
        alerts.update(alertStatus, !audibleWarnings.isSelected(), volume.getValue() / 100);
    }

    private void updateAudioControls() {
        boolean supported = audioStatus != AudioStatus.FIXED_VOLUME && audioStatus != AudioStatus.UNAVAILABLE;
        volume.setDisable(!audibleWarnings.isSelected() || !supported);
        String note = switch (audioStatus) {
            case UNCHECKED, READY -> "";
            case FIXED_VOLUME -> "Volume is fixed by this audio device.";
            case UNAVAILABLE -> "No compatible audio output. Visual warnings are active.";
        };
        audioNote.setText(note);
        audioNote.setVisible(!note.isEmpty());
    }

    @Override
    public void close() {
        timer.stop();
        alerts.close();
        monitoring.close();
    }
}
