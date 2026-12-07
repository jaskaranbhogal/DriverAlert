package com.driveralert.controller;

import com.driveralert.assessment.AlertCoordinator;
import com.driveralert.capture.InputSource;
import com.driveralert.detection.CalibrationService;
import com.driveralert.model.AssessmentSettings;
import com.driveralert.model.DetectionProfile;
import com.driveralert.model.FatigueAssessment;
import com.driveralert.model.DetectionProfile.Mode;
import com.driveralert.model.DriverStatus;
import com.driveralert.model.FatigueSettings;
import com.driveralert.model.DistractionReading;
import com.driveralert.model.HeadPoseMetrics;
import com.driveralert.model.MouthMetrics;
import com.driveralert.model.SessionSummary;
import com.driveralert.ui.SessionSummaryDialog;
import com.driveralert.ui.SessionHistoryView;
import com.driveralert.storage.AppData;
import com.driveralert.model.MonitoringResult;
import com.driveralert.service.AlertService;
import com.driveralert.service.AlertService.AudioStatus;
import com.driveralert.service.MonitoringService;
import com.driveralert.service.MonitoringService.Snapshot;
import com.driveralert.service.MonitoringService.State;
import com.driveralert.ui.AssessmentSettingsDialog;
import com.driveralert.ui.DashboardReadings;
import com.driveralert.ui.FatigueAssessmentPanel;
import com.driveralert.ui.DashboardReadings.Status;
import com.driveralert.ui.EarChart;
import com.driveralert.ui.EarHistory;
import com.driveralert.ui.HeadPosePanel;
import com.driveralert.ui.PoseOverlay;
import com.driveralert.ui.PoseSettingsDialog;
import com.driveralert.ui.DistractionPanel;
import com.driveralert.ui.VisionSettingsDialog;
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
import javafx.scene.control.ChoiceBox;
import javafx.scene.control.ProgressBar;
import javafx.scene.control.TextField;
import javafx.stage.FileChooser;
import javafx.util.StringConverter;
import javafx.scene.control.Label;
import javafx.scene.control.Slider;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.ToggleButton;
import javafx.scene.image.ImageView;
import javafx.scene.image.PixelFormat;
import javafx.scene.image.WritableImage;
import javafx.scene.input.ScrollEvent;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Pane;

import static com.driveralert.ui.DashboardReadings.UNAVAILABLE;

public final class DashboardController implements AutoCloseable {
    private static final String EAR = "Eye aspect ratio";
    private static final String MAR = "Mouth aspect ratio";
    private static final String CLOSURE = "Rolling eye closure";
    private static final String POSE = "Head pose";
    private static final String SCORE = "Fatigue score";
    private static final String DISTRACTION = "Distraction score";
    private static final String PHONE = "Phone confidence";
    private static final long CHART_INTERVAL = TimeUnit.MILLISECONDS.toNanos(100);

    @FXML private Pane dashboard;
    @FXML private Pane previewPane;
    @FXML private Pane cameraPanel;
    @FXML private ScrollPane telemetryScroll;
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
    @FXML private Pane thresholdLegend;
    @FXML private HeadPosePanel posePanel;
    @FXML private FatigueAssessmentPanel assessmentPanel;
    @FXML private DistractionPanel distractionPanel;
    @FXML private Label activeVisionProvider;
    @FXML private Button visionSettingsButton;
    @FXML private PoseOverlay poseOverlay;
    @FXML private HBox overlayLegend;
    @FXML private HBox poseChartLegend;
    @FXML private HBox singleTraceLegend;
    @FXML private Label chartLabel;
    @FXML private ChoiceBox<String> chartSeries;
    @FXML private CheckBox mouthOverlay;
    @FXML private Label mouthStatus;
    @FXML private Label fatigueCoverage;
    @FXML private Label currentMar;
    @FXML private Label mouthDuration;
    @FXML private Label potentialYawns;
    @FXML private Label rollingClosure;
    @FXML private Label blinkRate;
    @FXML private Label averageBlink;
    @FXML private TextField mouthOpenThreshold;
    @FXML private TextField mouthCloseThreshold;
    @FXML private TextField yawnDuration;
    @FXML private TextField rollingWindow;
    @FXML private TextField minimumValid;
    @FXML private TextField minimumCoverage;

    @FXML private Button webcamButton;
    @FXML private Button videoButton;
    @FXML private Button calibrateButton;
    @FXML private Button cancelCalibration;
    @FXML private Button summaryButton;
    @FXML private Button applyDetection;
    @FXML private Button resetDetection;
    @FXML private Label sourceChip;
    @FXML private Label previewSource;
    @FXML private Label inputName;
    @FXML private Label activeThresholds;
    @FXML private Label calibrationMessage;
    @FXML private Label sensitivityValue;
    @FXML private Label settingsMessage;
    @FXML private Label settingsState;
    private boolean loadingSettings;
    @FXML private ProgressBar calibrationBar;
    @FXML private ChoiceBox<Mode> thresholdMode;
    @FXML private TextField manualClose;
    @FXML private TextField manualReopen;
    @FXML private TextField cautionDuration;
    @FXML private TextField warningDuration;
    @FXML private Slider sensitivity;

    private DetectionProfile displayedProfile;
    private FatigueSettings displayedFatigueSettings;
    private DetectionProfile savedCalibration;
    private SessionSummary displayedSummary;

    private final MonitoringService monitoring = new MonitoringService(AppData.modelDirectory());
    private final AlertService alerts = new AlertService();
    private final DashboardReadings readings = new DashboardReadings();
    private final EarHistory history = new EarHistory();
    private final EarHistory mouthHistory = new EarHistory();
    private final EarHistory closureHistory = new EarHistory();
    private final EarHistory posePitch = new EarHistory();
    private final EarHistory poseYaw = new EarHistory();
    private final EarHistory poseRoll = new EarHistory();
    private final EarHistory scoreHistory = new EarHistory();
    private final EarHistory distractionHistory = new EarHistory();
    private final EarHistory phoneHistory = new EarHistory();
    private DistractionReading currentDistraction = DistractionReading.empty(0);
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
    private FatigueAssessment currentAssessment = FatigueAssessment.idle(AssessmentSettings.defaults(), 0);
    private AudioStatus audioStatus;
    private long displayedSeconds = Long.MIN_VALUE;
    private Long chartUpdatedAt;
    private Preview shownPreview;
    private java.util.function.BooleanSupplier liveViewSelected = () -> true;

    public void connectHistory(SessionHistoryView history,
                               java.util.function.BooleanSupplier liveViewSelected) {
        this.liveViewSelected = liveViewSelected;
        history.setLatestSession(monitoring::completedRecord);
        monitoring.onCompletion(history::completedOnWorker);
    }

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
        calibrateButton.setTooltip(new javafx.scene.control.Tooltip(
                "Face the camera and keep your eyes naturally open for five seconds."));
        chartSeries.setTooltip(new javafx.scene.control.Tooltip(
                "Choose EAR, mouth opening, rolling eye closure, head pose or experimental fatigue score."));
        settingsButton.setTooltip(new javafx.scene.control.Tooltip(
                "Adjust overlays, alerts and experimental thresholds."));
        summaryButton.setTooltip(new javafx.scene.control.Tooltip(
                "Review the latest completed session. Save it from Session history."));
        settingsPanel.visibleProperty().bind(settingsButton.selectedProperty());
        settingsPanel.managedProperty().bind(settingsPanel.visibleProperty());
        settingsButton.selectedProperty().addListener((observable, previous, open) -> {
            if (open) {
                telemetryScroll.setVvalue(0);
            }
        });
        cameraPanel.addEventHandler(ScrollEvent.SCROLL, event -> {
            double travel = telemetryScroll.getContent().getLayoutBounds().getHeight()
                    - telemetryScroll.getViewportBounds().getHeight();
            if (travel > 0 && event.getDeltaY() != 0 && !event.isControlDown()) {
                telemetryScroll.setVvalue(Math.clamp(telemetryScroll.getVvalue() - event.getDeltaY() / travel, 0, 1));
                event.consume();
            }
        });
        var compact = PseudoClass.getPseudoClass("compact");
        dashboard.heightProperty().addListener((observable, previous, height) ->
                dashboard.pseudoClassStateChanged(compact, height.doubleValue() < 650));
        graphPanel.visibleProperty().bind(showGraph.selectedProperty());
        graphPanel.managedProperty().bind(graphPanel.visibleProperty());
        showGraph.selectedProperty().addListener((observable, previous, selected) -> chartUpdatedAt = null);
        landmarkOverlay.selectedProperty().addListener((observable, previous, selected) ->
                monitoring.setLandmarkOverlay(selected));
        mouthOverlay.selectedProperty().addListener((observable, previous, selected) ->
                monitoring.setMouthOverlay(selected));
        posePanel.connect(monitoring);
        poseOverlay.attach(preview);
        overlayLegend.getChildren().add(HeadPosePanel.legend("X axis", "Y axis", "Z axis"));
        overlayLegend.managedProperty().bind(overlayLegend.visibleProperty());
        overlayLegend.visibleProperty().bind(poseOverlay.visibleProperty());
        poseChartLegend.getChildren().add(HeadPosePanel.legend("Pitch", "Yaw", "Roll"));
        poseChartLegend.managedProperty().bind(poseChartLegend.visibleProperty());
        singleTraceLegend.managedProperty().bind(singleTraceLegend.visibleProperty());
        distractionPanel.connect(monitoring);
        chartSeries.getItems().setAll(EAR, MAR, CLOSURE, POSE, SCORE, DISTRACTION, PHONE);
        chartSeries.setValue(EAR);
        chartSeries.valueProperty().addListener((observable, previous, selected) -> chartUpdatedAt = null);
        thresholdLegend.managedProperty().bind(thresholdLegend.visibleProperty());
        audibleWarnings.selectedProperty().addListener((observable, previous, selected) -> {
            updateAudioControls();
            updateAlert();
        });
        volume.valueProperty().addListener((observable, previous, value) -> {
            volumeValue.setText(Math.round(value.doubleValue()) + "%");
            updateAlert();
        });
        volumeValue.setText(Math.round(volume.getValue()) + "%");
        thresholdMode.getItems().setAll(Mode.values());
        thresholdMode.setConverter(new StringConverter<>() {
            @Override public String toString(Mode mode) {
                return mode == null ? "" : modeLabel(mode);
            }

            @Override public Mode fromString(String name) {
                throw new UnsupportedOperationException("Threshold mode is selected from the list.");
            }
        });
        thresholdMode.valueProperty().addListener((observable, previous, mode) -> {
            manualClose.setDisable(mode != Mode.MANUAL);
            manualReopen.setDisable(mode != Mode.MANUAL);
        });
        sensitivity.valueProperty().addListener((observable, previous, value) ->
                sensitivityValue.setText(String.format(Locale.ROOT, "Sensitivity %+d%%", Math.round(value.doubleValue()))));
        for (var field : new TextField[] {manualClose, manualReopen, cautionDuration, warningDuration,
                mouthOpenThreshold, mouthCloseThreshold, yawnDuration, rollingWindow, minimumValid, minimumCoverage}) {
            field.textProperty().addListener(observable -> markSettingsEdited());
        }
        thresholdMode.valueProperty().addListener(observable -> markSettingsEdited());
        sensitivity.valueProperty().addListener(observable -> markSettingsEdited());
        refresh();
        timer.start();
    }

    @FXML
    private void startMonitoring() {
        long requestedAt = System.nanoTime();
        if (monitoring.start()) {
            readings.begin(requestedAt);
            alerts.beginSession();
            clearCharts();
        }
        refresh();
    }

    @FXML
    private void stopMonitoring() {
        monitoring.stop();
        refresh();
    }

    @FXML
    private void chooseWebcam() {
        monitoring.selectSource(InputSource.webcam());
        refresh();
    }

    @FXML
    private void chooseVideo() {
        var chooser = new FileChooser();
        chooser.setTitle("Open recorded video");
        chooser.getExtensionFilters().setAll(
                new FileChooser.ExtensionFilter("Video files", "*.mp4", "*.mov", "*.mkv", "*.avi", "*.webm", "*.m4v"),
                new FileChooser.ExtensionFilter("All files", "*.*"));
        var chosen = chooser.showOpenDialog(dashboard.getScene().getWindow());
        if (chosen != null) {
            openVideo(chosen.toPath());
        }
    }

    public void openVideo(Path video) {
        monitoring.selectSource(InputSource.video(video));
        refresh();
    }

    @FXML
    private void calibrate() {
        monitoring.calibrate();
        refresh();
    }

    @FXML
    private void cancelCalibration() {
        monitoring.cancelCalibration();
        refresh();
    }

    @FXML
    private void applyDetectionSettings() {
        try {
            var mode = thresholdMode.getValue();
            var profile = mode == Mode.CALIBRATED && savedCalibration != null
                    ? savedCalibration : monitoring.latest().profile();
            boolean manual = mode == Mode.MANUAL;
            var fatigue = new FatigueSettings(number(mouthOpenThreshold), number(mouthCloseThreshold),
                    Long.parseLong(yawnDuration.getText().trim()), secondsInMillis(rollingWindow),
                    secondsInMillis(minimumValid), number(minimumCoverage) / 100);
            monitoring.configure(profile.edited(mode, manual ? Double.parseDouble(manualClose.getText().trim()) : 0,
                    manual ? Double.parseDouble(manualReopen.getText().trim()) : 0,
                    (int) Math.round(sensitivity.getValue()), Long.parseLong(cautionDuration.getText().trim()),
                    Long.parseLong(warningDuration.getText().trim())), fatigue);
            settingsState.setText("Detection settings are applied.");
            settingsMessage.setVisible(false);
            refresh();
            return;
        } catch (NumberFormatException e) {
            settingsMessage.setText("Enter numerical thresholds and coverage, and whole-number durations in the listed units.");
        } catch (ArithmeticException e) {
            settingsMessage.setText("Rolling durations are too large.");
        } catch (IllegalArgumentException e) {
            settingsMessage.setText(e.getMessage());
        }
        settingsMessage.setVisible(true);
    }

    @FXML
    private void resetDetectionSettings() {
        var defaults = DetectionProfile.defaults();
        savedCalibration = null;
        monitoring.configure(defaults, FatigueSettings.defaults());
        displayedProfile = null;
        displayedFatigueSettings = null;
        settingsState.setText("Detection settings are applied.");
        settingsMessage.setText("Detection defaults restored.");
        settingsMessage.setVisible(true);
        refresh();
    }

    @FXML
    private void showPoseSettings() {
        PoseSettingsDialog.show(dashboard.getScene().getWindow(), monitoring);
    }

    @FXML
    private void showVisionSettings() {
        VisionSettingsDialog.show(dashboard.getScene().getWindow(), monitoring);
    }

    @FXML
    private void showAssessmentSettings() {
        AssessmentSettingsDialog.show(dashboard.getScene().getWindow(), monitoring);
    }

    @FXML
    private void showSummary() {
        var summary = monitoring.completedSummary();
        if (summary != null) {
            SessionSummaryDialog.show(dashboard.getScene().getWindow(), summary, monitoring.completedRecord().distraction());
        }
    }

    private void loadDetectionSettings(DetectionProfile profile) {
        loadingSettings = true;
        thresholdMode.setValue(profile.mode());
        manualClose.setText(Double.toString(profile.base().closureThreshold()));
        manualReopen.setText(Double.toString(profile.base().reopeningThreshold()));
        cautionDuration.setText(Long.toString(profile.base().cautionMillis()));
        warningDuration.setText(Long.toString(profile.base().warningMillis()));
        sensitivity.setValue(profile.sensitivityPercent());
        loadingSettings = false;
    }

    private void loadFatigueSettings(FatigueSettings settings) {
        loadingSettings = true;
        mouthOpenThreshold.setText(Double.toString(settings.mouthOpenThreshold()));
        mouthCloseThreshold.setText(Double.toString(settings.mouthCloseThreshold()));
        yawnDuration.setText(Long.toString(settings.minimumYawnMillis()));
        rollingWindow.setText(Long.toString(settings.windowMillis() / 1000));
        minimumValid.setText(Long.toString(settings.minimumValidMillis() / 1000));
        minimumCoverage.setText(java.math.BigDecimal.valueOf(settings.minimumCoverage())
                .movePointRight(2).stripTrailingZeros().toPlainString());
        loadingSettings = false;
    }

    private void markSettingsEdited() {
        if (!loadingSettings) {
            settingsState.setText("Unapplied changes. Select Apply to update detection.");
            settingsMessage.setVisible(false);
        }
    }

    private static double number(TextField field) {
        return Double.parseDouble(field.getText().trim());
    }

    private static long secondsInMillis(TextField field) {
        return Math.multiplyExact(Long.parseLong(field.getText().trim()), 1000);
    }

    private static String modeLabel(Mode mode) {
        return switch (mode) {
            case DEFAULT -> "Default";
            case CALIBRATED -> "Automatic (calibrated)";
            case MANUAL -> "Manual";
        };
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
            clearChangedEyeCharts(snapshot);
            var pose = snapshot.poseAt(now);
            currentAssessment = snapshot.assessmentAt(now);
            currentDistraction = snapshot.distractionAt(now);
            visionSettingsButton.setDisable(running || snapshot.state() == State.STARTING || snapshot.state() == State.STOPPING);
            if (running) {
                observeCharts(detection);
                observePoseChart(pose, detection);
                observeAssessmentChart(currentAssessment, detection);
                if (rendered != null && rendered.distraction().segment() != currentDistraction.segment()) {
                    distractionHistory.breakTrace();
                    phoneHistory.breakTrace();
                }
                long time = currentDistraction.timestamp();
                long maxGap = detection.settings().maximumObservationGapMillis();
                distractionHistory.observe(time, currentDistraction.score() == null ? Double.NaN
                        : currentDistraction.score(), maxGap);
                phoneHistory.observe(time, currentDistraction.phoneConfidence() == null ? Double.NaN
                        : 100 * currentDistraction.phoneConfidence(), maxGap);
            } else if (rendered == null || snapshot.state() != rendered.state()) {
                clearCharts();
            }
            renderSnapshot(snapshot, detection, stale, detectionStale);
            posePanel.update(pose, running, snapshot.source().isVideo());
            assessmentPanel.update(currentAssessment);
            var vision = snapshot.visionAt(now);
            distractionPanel.show(vision, currentDistraction, running, snapshot.source().isVideo());
            activeVisionProvider.setText(vision.active() == null ? ""
                    : vision.active() == com.driveralert.model.VisionSettings.Provider.MODERN
                    ? "Vision · YuNet / Face Mesh" : "Vision · Haar / LBF");
            poseOverlay.update(pose.settings().showAxes() && pose.estimate().isPresent()
                    ? pose.estimate().get().axes() : null);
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
            long chartTime = running && snapshot.source().isVideo()
                    ? snapshot.detection().eyeMetrics().timestampNanos() : now;
            updateChart(snapshot.detection(), chartTime);
            chartUpdatedAt = now;
        }
        var summary = monitoring.completedSummary();
        summaryButton.setDisable(summary == null);
        if (summary != null && summary != displayedSummary
                && (snapshot.state() == State.IDLE || snapshot.state() == State.COMPLETED)) {
            displayedSummary = summary;
            if (liveViewSelected.getAsBoolean()) {
                showSummary();
            }
        }
        if (alerts.audioStatus() != audioStatus) {
            audioStatus = alerts.audioStatus();
            updateAudioControls();
        }
    }

    private void clearChangedEyeCharts(Snapshot snapshot) {
        if (rendered == null) {
            return;
        }
        var before = rendered.detection().settings();
        var after = snapshot.detection().settings();
        if (before.closureThreshold() != after.closureThreshold()
                || before.reopeningThreshold() != after.reopeningThreshold()) {
            history.clear();
            closureHistory.clear();
            chartUpdatedAt = null;
        }
    }

    private void clearCharts() {
        history.clear();
        mouthHistory.clear();
        closureHistory.clear();
        posePitch.clear();
        poseYaw.clear();
        poseRoll.clear();
        scoreHistory.clear();
        distractionHistory.clear();
        phoneHistory.clear();
        chartUpdatedAt = null;
    }

    private void observeCharts(MonitoringResult detection) {
        var fatigue = detection.fatigue();
        var eyes = detection.eyeMetrics();
        long timestamp = eyes.timestampNanos();
        long gap = detection.settings().maximumObservationGapMillis();
        if (rendered != null) {
            var previous = rendered.detection().fatigue();
            if (previous.mouthSegment() != fatigue.mouthSegment()) {
                mouthHistory.breakTrace();
            }
            if (previous.eyeSegment() != fatigue.eyeSegment()) {
                closureHistory.breakTrace();
            }
            if (previous.settings().mouthOpenThreshold() != fatigue.settings().mouthOpenThreshold()) {
                mouthHistory.clear();
            }
        }
        history.observe(eyes, gap);
        mouthHistory.observe(timestamp, fatigue.mouth().mar(), gap);
        boolean classifying = eyes.trackingValid() && detection.status() != DriverStatus.CALIBRATING;
        closureHistory.observe(timestamp, classifying ? fatigue.rollingClosurePercent() : Double.NaN, gap);
    }

    private void observePoseChart(HeadPoseMetrics pose, MonitoringResult detection) {
        long timestamp = detection.eyeMetrics().timestampNanos();
        long gap = detection.settings().maximumObservationGapMillis();
        if (rendered != null) {
            var previous = rendered.pose();
            if (!previous.calibration().neutral().equals(pose.calibration().neutral())) {
                posePitch.clear();
                poseYaw.clear();
                poseRoll.clear();
            } else if (previous.segment() != pose.segment()) {
                posePitch.breakTrace();
                poseYaw.breakTrace();
                poseRoll.breakTrace();
            }
        }
        var angles = pose.relative().orElse(null);
        posePitch.observe(timestamp, angles == null ? Double.NaN : angles.pitch(), gap);
        poseYaw.observe(timestamp, angles == null ? Double.NaN : angles.yaw(), gap);
        poseRoll.observe(timestamp, angles == null ? Double.NaN : angles.roll(), gap);
    }

    private void observeAssessmentChart(FatigueAssessment assessment, MonitoringResult detection) {
        if (rendered != null) {
            var previous = rendered.assessment();
            if (!previous.settings().equals(assessment.settings())) {
                scoreHistory.clear();
                chartUpdatedAt = null;
            } else if (previous.segment() != assessment.segment()) {
                scoreHistory.breakTrace();
            }
        }
        scoreHistory.observe(assessment.timestampNanos(), assessment.score().orElse(Double.NaN),
                detection.settings().maximumObservationGapMillis());
    }

    private void updateChart(MonitoringResult detection, long chartTime) {
        history.expire(chartTime);
        mouthHistory.expire(chartTime);
        closureHistory.expire(chartTime);
        posePitch.expire(chartTime);
        poseYaw.expire(chartTime);
        poseRoll.expire(chartTime);
        scoreHistory.expire(chartTime);
        distractionHistory.expire(chartTime);
        phoneHistory.expire(chartTime);
        if (!showGraph.isSelected()) {
            return;
        }
        String series = chartSeries.getValue();
        earChart.setAccessibleText(series + " over the last 45 seconds");
        chartLabel.setText(switch (series) {
            case MAR -> "MAR";
            case CLOSURE -> "Closure %";
            case SCORE, DISTRACTION -> "Score / 100";
            case PHONE -> "Confidence %";
            default -> "Average EAR";
        });
        poseChartLegend.setVisible(POSE.equals(series));
        singleTraceLegend.setVisible(!POSE.equals(series));
        thresholdLegend.setVisible(EAR.equals(series) || MAR.equals(series));
        switch (series) {
            case MAR -> {
                double threshold = detection.fatigue().settings().mouthOpenThreshold();
                closureThreshold.setText(String.format(Locale.ROOT, "Open %.3f", threshold));
                earChart.update(mouthHistory, chartTime, threshold, 0.6, false);
            }
            case CLOSURE -> earChart.update(closureHistory, chartTime, Double.NaN, 100, true);
            case POSE -> earChart.updatePose(posePitch, poseYaw, poseRoll, chartTime);
            case SCORE -> earChart.update(scoreHistory, chartTime, Double.NaN, 100, false);
            case DISTRACTION -> earChart.update(distractionHistory, chartTime, Double.NaN, 100, false);
            case PHONE -> earChart.update(phoneHistory, chartTime, Double.NaN, 100, true);
            default -> {
                double threshold = detection.settings().closureThreshold();
                closureThreshold.setText(String.format(Locale.ROOT, "Closure %.3f", threshold));
                earChart.update(history, chartTime, threshold);
            }
        }
    }

    private void renderFatigue(MonitoringResult detection, boolean running, boolean live) {
        var fatigue = detection.fatigue();
        var mouth = fatigue.mouth();
        boolean mouthValid = live && mouth.status() != MouthMetrics.Status.UNAVAILABLE;
        mouthStatus.setText(mouthValid ? switch (mouth.status()) {
            case NORMAL -> "Mouth tracked";
            case MOUTH_OPEN -> "Mouth open";
            case POSSIBLE_YAWN -> "Possible yawn";
            case UNAVAILABLE -> "Mouth unavailable";
        } : "Mouth unavailable");
        currentMar.setText(DashboardReadings.ear(mouthValid, mouth.mar()));
        mouthDuration.setText(mouthValid ? mouth.openingMillis() + " ms" : UNAVAILABLE);
        potentialYawns.setText(running ? Integer.toString(mouth.potentialYawns()) : UNAVAILABLE);
        averageBlink.setText(running && fatigue.eyeEvents().averageBlinkMillis().isPresent()
                ? fatigue.eyeEvents().averageBlinkMillis().getAsLong() + " ms" : UNAVAILABLE);
        rollingClosure.setText(DashboardReadings.metric(live, fatigue.rollingClosurePercent(), "%.1f%%"));
        blinkRate.setText(DashboardReadings.metric(live, fatigue.blinksPerMinute(), "%.1f"));
        fatigueCoverage.setText(String.format(Locale.ROOT, "Eye coverage %s · Mouth coverage %s · Yawns/min %s%s",
                DashboardReadings.metric(live, fatigue.eyeCoverage() * 100, "%.0f%%"),
                DashboardReadings.metric(live, fatigue.mouthCoverage() * 100, "%.0f%%"),
                DashboardReadings.metric(live, fatigue.yawnsPerMinute(), "%.1f"),
                live && !Double.isFinite(fatigue.rollingClosurePercent()) ? " · Collecting eye data" : ""));
    }

    private void renderSnapshot(Snapshot snapshot, MonitoringResult detection, boolean stale, boolean detectionStale) {
        State state = snapshot.state();
        boolean running = state == State.RUNNING;
        boolean live = running && !stale && !detectionStale;

        boolean video = snapshot.source().isVideo();
        renderInputControls(snapshot, running, video);
        cameraStatus.setText(switch (state) {
            case IDLE -> video ? "Ready" : "Disconnected";
            case COMPLETED -> "Completed";
            case STARTING -> stale ? "Startup stalled" : "Starting";
            case RUNNING -> stale ? "Stream stalled" : video ? "Playing" : "Connected";
            case STOPPING -> stale ? "Release stalled" : "Stopping";
            case FAILED -> "Unavailable";
        });
        startButton.setDisable(state != State.IDLE && state != State.FAILED && state != State.COMPLETED);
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
        renderFatigue(detection, running, live);

        String error = stale ? switch (state) {
            case STARTING -> video ? "Video startup stalled. Stop and check the file." : "Camera startup stalled. Check for a camera permission prompt or stop monitoring.";
            case STOPPING -> video ? "Video release stalled. Close DriverAlert if it persists." : "Camera release stalled. Close DriverAlert if the camera does not disconnect.";
            default -> video ? "Video decoding stalled. Stop and check the file." : "The camera stopped delivering frames. Stop and restart monitoring to reconnect.";
        } : snapshot.error();
        errorMessage.setText(error);
        errorMessage.setVisible(!error.isEmpty());
        previewPlaceholder.setText(switch (state) {
            case IDLE -> video ? "Choose Play video to analyze this recording" : "Choose Start for webcam monitoring, or open a video";
            case COMPLETED -> "Video completed";
            case STARTING -> video ? "Opening video…" : "Opening camera…";
            case STOPPING -> video ? "Closing video…" : "Releasing camera…";
            case FAILED -> video ? "Video unavailable" : "Camera unavailable";
            case RUNNING -> video ? "Waiting for video frames" : "Waiting for camera frames";
        });
        var overlay = monitoring.visionSettings();
        boolean advancedOverlay = overlay.denseOverlay() || overlay.irisOverlay() || overlay.phoneOverlay();
        renderPreview(stale || detectionStale && advancedOverlay ? null : snapshot.preview());
    }

    private void renderInputControls(Snapshot snapshot, boolean running, boolean video) {
        boolean busy = running || snapshot.state() == State.STARTING || snapshot.state() == State.STOPPING;
        boolean collecting = snapshot.calibration().state() == CalibrationService.State.COLLECTING;
        webcamButton.setDisable(busy || !video);
        videoButton.setDisable(busy);
        calibrateButton.setDisable(!running || video || collecting);
        calibrateButton.setText(switch (snapshot.calibration().state()) {
            case SUCCEEDED -> "Recalibrate";
            case FAILED, CANCELED -> "Retry calibration";
            default -> snapshot.profile().mode() == Mode.CALIBRATED ? "Recalibrate" : "Calibrate";
        });
        cancelCalibration.setVisible(collecting);
        applyDetection.setDisable(collecting || snapshot.state() == State.STOPPING);
        resetDetection.setDisable(collecting || snapshot.state() == State.STOPPING);
        String startText = video ? (snapshot.state() == State.COMPLETED ? "Replay" : "Play video") : "Start";
        startButton.setText(startText);
        startButton.setAccessibleText(video ? startText : "Start Monitoring");
        sourceChip.setText(video ? "Video" : "Camera");
        previewSource.setText(video ? "Recorded video" : "Webcam");
        inputName.setText(video ? snapshot.source().path().getFileName().toString() : "Live webcam");

        var profile = snapshot.profile();
        if (!profile.equals(displayedProfile)) {
            displayedProfile = profile;
            if (profile.mode() == Mode.CALIBRATED) {
                savedCalibration = profile;
            }
            loadDetectionSettings(profile);
        }
        var fatigueSettings = snapshot.detection().fatigue().settings();
        if (!fatigueSettings.equals(displayedFatigueSettings)) {
            displayedFatigueSettings = fatigueSettings;
            loadFatigueSettings(fatigueSettings);
        }
        var settings = snapshot.detection().settings();
        String baseline = profile.mode() == Mode.CALIBRATED
                ? String.format(Locale.ROOT, " · Baseline %.3f", profile.baselineEar()) : "";
        activeThresholds.setText(String.format(Locale.ROOT, "Active EAR · %s · Close %.3f · Reopen %.3f%s",
                modeLabel(profile.mode()), settings.closureThreshold(), settings.reopeningThreshold(), baseline));

        var progress = snapshot.calibration();
        calibrationBar.setProgress(progress.fraction());
        calibrationBar.setVisible(collecting);
        calibrationMessage.setText(collecting || progress.state() == CalibrationService.State.SUCCEEDED
                || progress.state() == CalibrationService.State.FAILED
                ? progress.message() + "  " + progress.samples() + " samples" : progress.message());
        calibrationMessage.setVisible(!progress.message().isEmpty());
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
        var signal = AlertCoordinator.signal(alertStatus, currentAssessment, currentDistraction,
                monitoring.distractionSettings().audio());
        if (currentDistraction.warningActive()
                && (signal == AlertCoordinator.Signal.DIRECT_EAR || signal == AlertCoordinator.Signal.COMBINED)) {
            alerts.suppressDistraction(currentDistraction.warnings());
        }
        int episode = signal == AlertCoordinator.Signal.DISTRACTION
                ? currentDistraction.warnings() : currentAssessment.notifications();
        alerts.update(signal, episode, !audibleWarnings.isSelected(), volume.getValue() / 100);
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

    public java.util.concurrent.CompletableFuture<Void> whenMonitoringIdle() {
        return monitoring.whenIdle();
    }

    @Override
    public void close() {
        timer.stop();
        alerts.close();
        monitoring.close();
    }
}
