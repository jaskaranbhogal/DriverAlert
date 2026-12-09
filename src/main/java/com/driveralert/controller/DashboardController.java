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
import com.driveralert.model.VisionSettings;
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
import com.driveralert.ui.ProductInfoView;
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
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ChoiceBox;
import javafx.scene.control.ProgressBar;
import javafx.scene.control.TextField;
import javafx.scene.control.TitledPane;
import javafx.scene.control.Tooltip;
import javafx.stage.FileChooser;
import javafx.util.StringConverter;
import javafx.scene.control.Label;
import javafx.scene.control.Slider;
import javafx.scene.control.ScrollPane;
import javafx.scene.image.ImageView;
import javafx.scene.image.PixelFormat;
import javafx.scene.image.WritableImage;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Pane;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.StackPane;
import javafx.scene.shape.Rectangle;
import javafx.scene.layout.VBox;

import static com.driveralert.ui.WorkspaceCards.*;

import static com.driveralert.ui.DashboardReadings.UNAVAILABLE;

public final class DashboardController implements AutoCloseable {
    private static final String EAR = "Eye aspect ratio";
    private static final String MAR = "Mouth aspect ratio";
    private static final String CLOSURE = "Rolling eye closure";
    private static final String POSE = "Head pose";
    private static final String SCORE = "Fatigue score";
    private static final String DISTRACTION = "Distraction score";
    private static final String PHONE = "Phone confidence";
    private static final PseudoClass AVAILABLE = PseudoClass.getPseudoClass("available");
    private static final PseudoClass PENDING = PseudoClass.getPseudoClass("pending");
    private static final PseudoClass CAUTION = PseudoClass.getPseudoClass("caution");
    private static final PseudoClass CRITICAL = PseudoClass.getPseudoClass("critical");
    private static final long CHART_INTERVAL = TimeUnit.MILLISECONDS.toNanos(100);

    @FXML private Pane dashboard;
    @FXML private Pane previewPane;
    @FXML private ImageView preview;
    @FXML private Label previewPlaceholder;
    @FXML private Button startButton;
    @FXML private Button stopButton;
    @FXML private Pane settingsPanel;
    @FXML private FlowPane cameraPreferences;
    @FXML private VBox audioPreferences;
    @FXML private Label liveEyes;
    @FXML private Label liveMouth;
    @FXML private Label liveHead;
    @FXML private Label inattentionLabel;
    @FXML private Label inattentionEvents;
    @FXML private CheckBox landmarkOverlay;
    @FXML private CheckBox audibleWarnings;
    @FXML private CheckBox showGraph;
    @FXML private Slider volume;
    @FXML private Label volumeValue;
    @FXML private Label audioNote;
    @FXML private Pane statusPanel;
    @FXML private Label detectionStatus;
    @FXML private Label statusDetail;
    private final Label faceStatus = text("", "muted");
    private final Label landmarkCount = text("", "muted");
    private final Label processingFps = text(UNAVAILABLE, "muted");
    private final Label averageEar = text(UNAVAILABLE, "muted");
    private final Label leftEar = text(UNAVAILABLE, "muted");
    private final Label rightEar = text(UNAVAILABLE, "muted");
    private final Label blinkCount = text(UNAVAILABLE, "muted");
    private final Label closureTime = text(UNAVAILABLE, "muted");
    private final Label warningCount = text(UNAVAILABLE, "muted");
    @FXML private Label sessionDuration;
    @FXML private Pane graphPanel;
    @FXML private EarChart earChart;
    @FXML private Label closureThreshold;
    @FXML private HeadPosePanel posePanel;
    @FXML private FatigueAssessmentPanel assessmentPanel;
    @FXML private DistractionPanel distractionPanel;
    private final Label activeVisionProvider = text("", "muted");
    @FXML private Button visionSettingsButton;
    @FXML private PoseOverlay poseOverlay;
    @FXML private HBox poseChartLegend;
    @FXML private HBox singleTraceLegend;
    @FXML private Label chartLabel;
    @FXML private ChoiceBox<String> chartSeries;
    @FXML private CheckBox mouthOverlay;
    private final Label mouthStatus = text("", "muted");
    private final Label mouthConfidence = text(UNAVAILABLE, "muted");
    private final Label fatigueCoverage = text("", "muted");
    private final Label currentMar = text(UNAVAILABLE, "muted");
    private final Label mouthDuration = text(UNAVAILABLE, "muted");
    @FXML private Label potentialYawns;
    private final Label rollingClosure = text(UNAVAILABLE, "muted");
    private final Label blinkRate = text(UNAVAILABLE, "muted");
    private final Label averageBlink = text(UNAVAILABLE, "muted");
    @FXML private TextField mouthOpenThreshold;
    @FXML private TextField mouthCloseThreshold;
    @FXML private TextField wideMouthThreshold;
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
    @FXML private Label inputName;
    private final Label activeThresholds = text("", "muted");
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

    @FXML private Pane assessmentCard;
    @FXML private Label scoreHeading;
    @FXML private Label scoreState;
    @FXML private Label scoreValue;
    @FXML private Label scoreDetail;
    @FXML private ProgressBar scoreGauge;
    @FXML private Pane previewEmpty;
    @FXML private Label previewHint;

    private final Label trackingDebug = text("", "meta");
    private final Label trackingError = text("", "muted");
    private final CheckBox diagnosticMode = new CheckBox("Diagnostic mode");
    private final VBox diagnostics = card("Tracking diagnostics", faceStatus,
            new HBox(12, processingFps, landmarkCount), trackingDebug, trackingError);
    private final Label gazeDirection = text(UNAVAILABLE, "muted");
    private final Label poseDirection = text(UNAVAILABLE, "muted");
    private final Button captureMouth = new Button("Start mouth calibration");
    private final Button cancelMouth = new Button("Cancel");
    private final CheckBox autoMouth = new CheckBox("Use calibrated mouth thresholds");
    private final ProgressBar mouthCalibrationBar = new ProgressBar();
    private final Label mouthInstruction = text("", "muted");

    private final Label settingsProfile = text("", "muted");
    private final Label settingsClose = text(UNAVAILABLE, "metric-value");
    private final Label settingsReopen = text(UNAVAILABLE, "metric-value");

    private DetectionProfile displayedProfile;
    private FatigueSettings displayedFatigueSettings;
    private DetectionProfile savedCalibration;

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

    public void connectHistory(SessionHistoryView history) {
        history.setLatestSession(monitoring::completedRecord);
        monitoring.onCompletion(history::completedOnWorker);
    }

    @FXML
    private void initialize() {
        fitPreview(preview, previewPane);
        var frameClip = new Rectangle();
        frameClip.setArcWidth(20);
        frameClip.setArcHeight(20);
        frameClip.widthProperty().bind(previewPane.widthProperty());
        frameClip.heightProperty().bind(previewPane.heightProperty());
        previewPane.setClip(frameClip);
        calibrateButton.setTooltip(new Tooltip("Face the camera and keep your eyes naturally open for five seconds."));
        summaryButton.setTooltip(new Tooltip("Review the latest completed session. Save it from History."));
        inattentionLabel.setTooltip(new Tooltip("Confirmed inattention warnings in this session."));
        previewEmpty.visibleProperty().bind(preview.imageProperty().isNull());
        previewHint.managedProperty().bind(previewHint.textProperty().isNotEmpty());
        earChart.setWindowSeconds(15);
        graphPanel.visibleProperty().bind(showGraph.selectedProperty());
        graphPanel.managedProperty().bind(graphPanel.visibleProperty());
        showGraph.selectedProperty().addListener((observable, previous, selected) -> chartUpdatedAt = null);
        landmarkOverlay.selectedProperty().addListener((observable, previous, selected) ->
                monitoring.setLandmarkOverlay(selected));
        mouthOverlay.selectedProperty().addListener((observable, previous, selected) ->
                monitoring.setMouthOverlay(selected));
        posePanel.connect(monitoring);
        poseOverlay.attach(preview);
        poseChartLegend.getChildren().add(HeadPosePanel.legend("Pitch", "Yaw", "Roll"));
        poseChartLegend.managedProperty().bind(poseChartLegend.visibleProperty());
        singleTraceLegend.managedProperty().bind(singleTraceLegend.visibleProperty());
        distractionPanel.connect(monitoring);
        chartSeries.getItems().setAll(EAR, MAR, CLOSURE, POSE, SCORE, DISTRACTION, PHONE);
        chartSeries.setValue(EAR);
        chartSeries.valueProperty().addListener((observable, previous, selected) -> chartUpdatedAt = null);
        closureThreshold.managedProperty().bind(closureThreshold.visibleProperty());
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
                mouthOpenThreshold, mouthCloseThreshold, wideMouthThreshold, yawnDuration, rollingWindow, minimumValid, minimumCoverage}) {
            field.textProperty().addListener(observable -> markSettingsEdited());
        }
        thresholdMode.valueProperty().addListener(observable -> markSettingsEdited());
        sensitivity.valueProperty().addListener(observable -> markSettingsEdited());
        diagnostics.setId("diagnostics");
        diagnostics.managedProperty().bind(diagnostics.visibleProperty());
        diagnosticMode.setId("diagnosticMode");
        diagnosticMode.setTooltip(new Tooltip("Enable before starting a session. Read diagnostics in Analytics."));
        diagnosticMode.setOnAction(event -> {
            var vision = monitoring.visionSettings();
            monitoring.configureVision(new VisionSettings(vision.provider(), vision.lighting(), vision.denseOverlay(),
                    vision.irisOverlay(), vision.detectPhones(), vision.phoneOverlay(), vision.phoneConfidence(),
                    vision.phoneIntervalMillis(), diagnosticMode.isSelected()), monitoring.distractionSettings());
            rendered = null;
            refresh();
        });
        autoMouth.setSelected(true);
        autoMouth.setOnAction(event -> monitoring.useAutomaticMouth(autoMouth.isSelected()));
        captureMouth.setOnAction(event -> monitoring.advanceMouthCalibration());
        cancelMouth.setOnAction(event -> monitoring.cancelMouthCalibration());
        cancelMouth.managedProperty().bind(cancelMouth.visibleProperty());
        mouthCalibrationBar.setAccessibleText("Mouth sample capture progress");
        mouthCalibrationBar.managedProperty().bind(mouthCalibrationBar.visibleProperty());
        mouthInstruction.setWrapText(true);
        mouthInstruction.managedProperty().bind(mouthInstruction.visibleProperty());
        refresh();
        timer.start();
    }

    public ScrollPane analyticsPage() {
        var title = text("Analytics", "app-title");
        title.setMaxWidth(Double.MAX_VALUE);
        var header = new HBox(12, title, showGraph);
        header.setAlignment(javafx.geometry.Pos.CENTER_LEFT);
        HBox.setHgrow(title, Priority.ALWAYS);
        var eyes = card("Eye activity",
                metrics(metric("Average EAR", averageEar), metric("Left EAR", leftEar), metric("Right EAR", rightEar)),
                metrics(metric("Closure time", closureTime), metric("PERCLOS", rollingClosure), metric("Blinks", blinkCount)),
                metrics(metric("Average blink", averageBlink), metric("Blinks / min", blinkRate), metric("Eye alerts", warningCount)));
        var confidence = metric("Confidence", mouthConfidence);
        confidence.visibleProperty().bind(diagnostics.visibleProperty());
        confidence.managedProperty().bind(confidence.visibleProperty());
        var mouth = card("Mouth activity", mouthStatus,
                metrics(metric("MAR", currentMar), metric("Opening duration", mouthDuration)),
                metrics(metric("Potential yawns", copy(potentialYawns)), confidence), fatigueCoverage);
        var axesLegend = HeadPosePanel.legend("X axis", "Y axis", "Z axis");
        axesLegend.visibleProperty().bind(poseOverlay.visibleProperty());
        axesLegend.managedProperty().bind(axesLegend.visibleProperty());
        var tracking = card("Orientation and attention",
                metrics(metric("Head orientation", poseDirection), metric("Gaze direction", gazeDirection)),
                axesLegend, posePanel, distractionPanel);
        var page = page(header, graphPanel, columns(50, eyes, mouth), assessmentCard, tracking, diagnostics);
        page.setId("analyticsPage");
        return page;
    }

    public ScrollPane historyPage(SessionHistoryView history) {
        var heading = text("History", "app-title");
        heading.setMaxWidth(Double.MAX_VALUE);
        var toolbar = new HBox(12, heading, summaryButton);
        toolbar.setAlignment(javafx.geometry.Pos.CENTER_LEFT);
        HBox.setHgrow(heading, Priority.ALWAYS);
        return page(toolbar, history);
    }

    public VBox settingsPage() {
        var settingsPreview = new ImageView();
        settingsPreview.setAccessibleText("Calibration preview");
        settingsPreview.imageProperty().bind(preview.imageProperty());
        var noPreview = copy(previewPlaceholder);
        noPreview.visibleProperty().bind(settingsPreview.imageProperty().isNull());
        var previewFrame = new StackPane(settingsPreview, noPreview);
        previewFrame.getStyleClass().add("preview");
        previewFrame.setMinHeight(150);
        previewFrame.prefHeightProperty().bind(Bindings.createDoubleBinding(
                () -> Math.clamp(previewFrame.getWidth() * .75, 150, 290), previewFrame.widthProperty()));
        fitPreview(settingsPreview, previewFrame);

        var input = card("Camera and video", copy(inputName),
                new FlowPane(7, 6, linkedButton(webcamButton), linkedButton(videoButton)), cameraPreferences,
                new FlowPane(7, 7, visionSettingsButton, diagnosticMode), copy(activeVisionProvider));
        var calibration = card("Calibration",
                text("Eyes", "section-title"), settingsProfile,
                metrics(metric("Close threshold", settingsClose), metric("Reopen threshold", settingsReopen)),
                new FlowPane(7, 6, calibrateButton, cancelCalibration), calibrationBar, calibrationMessage,
                text("Mouth", "section-title"), autoMouth, new FlowPane(7, 6, captureMouth, cancelMouth),
                mouthCalibrationBar, mouthInstruction,
                text("Head pose", "section-title"), posePanel.calibrationControls(),
                text("Gaze", "section-title"), distractionPanel.calibrationControls());
        settingsPanel.getChildren().addFirst(activeThresholds);
        activeThresholds.setId("activeThresholds");
        var advanced = new TitledPane("Advanced detection", settingsPanel);
        advanced.setExpanded(false);
        var scroll = new ScrollPane(new VBox(12, input, card("Audio", audioPreferences), calibration, advanced,
                ProductInfoView.about()));
        scroll.setId("cameraSettingsScroll");
        scroll.setAccessibleText("Camera, audio, calibration, and advanced settings");
        scroll.getStyleClass().add("monitoring-viewport");
        scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        scroll.setFitToWidth(true);
        scroll.setMinSize(0, 0);
        var sourcePreview = card("Calibration preview", previewFrame);
        sourcePreview.setId("settingsSourcePreview");
        var content = columns(62, scroll, sourcePreview);
        javafx.scene.layout.GridPane.setFillHeight(scroll, true);
        var title = text("Settings", "app-title");
        var layout = new VBox(12, title, content);
        layout.getStyleClass().add("workspace-page");
        layout.setMinSize(0, 0);
        VBox.setVgrow(content, Priority.ALWAYS);
        return layout;
    }

    private static void fitPreview(ImageView image, Pane frame) {
        image.setManaged(false);
        image.setPreserveRatio(true);
        image.setSmooth(true);
        image.fitWidthProperty().bind(frame.widthProperty());
        image.fitHeightProperty().bind(frame.heightProperty());
        image.layoutXProperty().bind(Bindings.createDoubleBinding(
                () -> (frame.getWidth() - image.getLayoutBounds().getWidth()) / 2,
                frame.widthProperty(), image.layoutBoundsProperty()));
        image.layoutYProperty().bind(Bindings.createDoubleBinding(
                () -> (frame.getHeight() - image.getLayoutBounds().getHeight()) / 2,
                frame.heightProperty(), image.layoutBoundsProperty()));
    }

    private static Label copy(Label source) {
        var label = text("", "muted");
        label.textProperty().bind(source.textProperty());
        label.visibleProperty().bind(source.textProperty().isNotEmpty());
        label.managedProperty().bind(label.visibleProperty());
        return label;
    }

    private static Button linkedButton(Button source) {
        var button = new Button();
        button.textProperty().bind(source.textProperty());
        button.disableProperty().bind(source.disableProperty());
        button.setOnAction(event -> source.fire());
        return button;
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
        var chosen = chooser.showOpenDialog(workspaceWindow());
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
                    secondsInMillis(minimumValid), number(minimumCoverage) / 100, number(wideMouthThreshold));
            monitoring.configureForCurrentProvider(profile.edited(mode, manual ? Double.parseDouble(manualClose.getText().trim()) : 0,
                    manual ? Double.parseDouble(manualReopen.getText().trim()) : 0,
                    (int) Math.round(sensitivity.getValue()), Long.parseLong(cautionDuration.getText().trim()),
                    Long.parseLong(warningDuration.getText().trim())), fatigue);
            setSettingsPending(false);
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
        monitoring.resetMouthProfiles();
        monitoring.configure(defaults, FatigueSettings.defaults());
        displayedProfile = null;
        displayedFatigueSettings = null;
        setSettingsPending(false);
        settingsMessage.setText("Detection defaults restored.");
        settingsMessage.setVisible(true);
        refresh();
    }

    @FXML
    private void showPoseSettings() {
        PoseSettingsDialog.show(workspaceWindow(), monitoring);
    }

    @FXML
    private void showVisionSettings() {
        VisionSettingsDialog.show(workspaceWindow(), monitoring);
    }

    @FXML
    private void showAssessmentSettings() {
        AssessmentSettingsDialog.show(workspaceWindow(), monitoring);
    }

    private javafx.stage.Window workspaceWindow() {
        var scene = dashboard.getScene();
        return (scene == null ? settingsPanel.getScene() : scene).getWindow();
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
        wideMouthThreshold.setText(Double.toString(settings.wideMouthThreshold()));
        yawnDuration.setText(Long.toString(settings.minimumYawnMillis()));
        rollingWindow.setText(Long.toString(settings.windowMillis() / 1000));
        minimumValid.setText(Long.toString(settings.minimumValidMillis() / 1000));
        minimumCoverage.setText(java.math.BigDecimal.valueOf(settings.minimumCoverage())
                .movePointRight(2).stripTrailingZeros().toPlainString());
        loadingSettings = false;
    }

    private void markSettingsEdited() {
        if (!loadingSettings) {
            setSettingsPending(true);
            settingsMessage.setVisible(false);
        }
    }

    private void setSettingsPending(boolean pending) {
        settingsState.setText(pending ? "Unapplied changes. Select Apply to update detection."
                : "Detection settings are applied.");
        settingsState.pseudoClassStateChanged(PENDING, pending);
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
            renderSnapshot(snapshot, detection, pose, stale, detectionStale);
            posePanel.update(pose, running, snapshot.source().isVideo());
            assessmentPanel.update(currentAssessment);
            renderScore(displayedStatus);
            var vision = snapshot.visionAt(now);
            var features = vision.features();
            boolean debug = monitoring.visionSettings().trackingDebug();
            diagnosticMode.setSelected(debug);
            diagnosticMode.setDisable(running || snapshot.state() == State.STARTING || snapshot.state() == State.STOPPING);
            diagnostics.setVisible(debug);
            posePanel.setDiagnostics(debug);
            distractionPanel.setDiagnostics(debug);
            if (debug) {
                trackingError.setText(snapshot.error());
                var thresholds = detection.fatigue().settings();
                trackingDebug.setText(String.format(Locale.ROOT,
                        "Face %s · left eye %s · right eye %s · pose %s · iris %s%n"
                        + "YuNet %s · mesh presence %s · raw MAR %s · filtered MAR %s%n"
                        + "Close %.3f · open %.3f · wide %.3f · %d ms%n%s",
                        features.face(), features.leftEye(), features.rightEye(), features.pose(), features.iris(),
                        diagnostic(features.detectorConfidence()), diagnostic(features.meshPresence()),
                        diagnostic(features.rawMouth()), diagnostic(detection.fatigue().mouth().mar()),
                        thresholds.mouthCloseThreshold(), thresholds.mouthOpenThreshold(),
                        thresholds.wideMouthThreshold(), thresholds.minimumYawnMillis(), features.rejection()).strip());
            }
            distractionPanel.show(vision, currentDistraction, running, snapshot.source().isVideo());
            gazeDirection.setText(switch (currentDistraction.gaze().direction()) {
                case UNAVAILABLE -> "Unavailable";
                case FORWARD -> "Forward";
                case LEFT -> "Left";
                case RIGHT -> "Right";
                case UP -> "Up";
                case DOWN -> "Down";
            });
            poseDirection.setText(DashboardReadings.head(pose, running && !stale && !detectionStale).label());
            activeVisionProvider.setText(vision.active() == null ? ""
                    : vision.active() == com.driveralert.model.VisionSettings.Provider.MODERN
                    ? "Vision · YuNet / Face Mesh" : "Vision · Haar / LBF");
            poseOverlay.update(pose.settings().showAxes() && pose.estimate().isPresent()
                    ? pose.estimate().get().axes() : null);
            rendered = snapshot;
            renderedStale = stale;
            renderedDetectionStale = detectionStale;
        }

        var mouthCalibration = monitoring.mouthCalibrationStatus();
        captureMouth.setText(mouthCalibration.active() ? "Capture sample" : "Start mouth calibration");
        captureMouth.setDisable(!running || snapshot.source().isVideo() || mouthCalibration.capturing()
                || snapshot.calibration().state() == CalibrationService.State.COLLECTING);
        autoMouth.setSelected(mouthCalibration.automatic());
        autoMouth.setDisable(snapshot.source().isVideo() || mouthCalibration.active());
        cancelMouth.setVisible(running && mouthCalibration.active());
        String mouthMessage = mouthCalibration.message();
        if (running && !snapshot.source().isVideo() && mouthMessage.isEmpty()) {
            mouthMessage = mouthCalibration.automatic() && mouthCalibration.calibrated()
                    ? "Using calibrated thresholds for the active provider." : "Using manual thresholds for the active provider.";
        }
        mouthInstruction.setText(mouthMessage);
        mouthInstruction.setVisible(running && !mouthMessage.isEmpty());
        mouthCalibrationBar.setProgress(mouthCalibration.progress());
        mouthCalibrationBar.setVisible(running && mouthCalibration.capturing());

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
        summaryButton.setDisable(monitoring.completedSummary() == null);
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
        earChart.setAccessibleText(series + " over the last 15 seconds");
        chartLabel.setText(switch (series) {
            case MAR -> "MAR";
            case CLOSURE -> "Closure %";
            case SCORE, DISTRACTION -> "Score / 100";
            case PHONE -> "Confidence %";
            default -> "Average EAR";
        });
        poseChartLegend.setVisible(POSE.equals(series));
        singleTraceLegend.setVisible(!POSE.equals(series));
        closureThreshold.setVisible(EAR.equals(series) || MAR.equals(series));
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
                double reopening = detection.settings().reopeningThreshold();
                closureThreshold.setText(String.format(Locale.ROOT, "Close %.3f · Reopen %.3f", threshold, reopening));
                earChart.updateThresholds(history, chartTime, threshold, reopening);
            }
        }
    }

    private static String diagnostic(double value) {
        return Double.isFinite(value) ? String.format(Locale.ROOT, "%.3f", value) : UNAVAILABLE;
    }

    private void renderFatigue(MonitoringResult detection, boolean running, boolean live) {
        var fatigue = detection.fatigue();
        var mouth = fatigue.mouth();
        boolean mouthValid = live && mouth.status() != MouthMetrics.Status.UNAVAILABLE;
        mouthStatus.setText(DashboardReadings.mouth(mouth.status(), live).label());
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

    private void renderSnapshot(Snapshot snapshot, MonitoringResult detection, HeadPoseMetrics pose,
                                boolean stale, boolean detectionStale) {
        State state = snapshot.state();
        boolean running = state == State.RUNNING;
        boolean live = running && !stale && !detectionStale;
        boolean video = snapshot.source().isVideo();
        renderInputControls(snapshot, running, video);
        startButton.setDisable(state != State.IDLE && state != State.FAILED && state != State.COMPLETED);
        stopButton.setDisable(state != State.STARTING && !running);
        var vision = snapshot.vision();
        String tracking = snapshot.tracking();
        if (live && Double.isFinite(vision.quality())) tracking += String.format(Locale.ROOT, " · face %.0f%%", vision.quality() * 100);
        faceStatus.setText(live ? tracking : "Tracking unavailable");
        mouthConfidence.setText(DashboardReadings.metric(live, vision.features().mouthConfidence() * 100, "%.0f%%"));
        landmarkCount.setText(live ? snapshot.landmarks() + " landmarks" : UNAVAILABLE + " landmarks");
        processingFps.setText(DashboardReadings.fps(live, snapshot.fps()));

        Status status = DashboardReadings.liveStatus(state, detection, stale, detectionStale, video,
                pose, currentAssessment, currentDistraction);
        if (status != displayedStatus) {
            if (displayedStatus != null) statusPanel.getStyleClass().remove(displayedStatus.style);
            statusPanel.getStyleClass().add(status.style);
            detectionStatus.setText(status.title);
            statusDetail.setText(status.detail);
            displayedStatus = status;
        }
        showIndicator(liveEyes, DashboardReadings.eyes(detection, live));
        showIndicator(liveMouth, DashboardReadings.mouth(detection.fatigue().mouth().status(), live));
        showIndicator(liveHead, DashboardReadings.head(pose, live));
        inattentionEvents.setText(running ? Integer.toString(currentDistraction.warnings()) : UNAVAILABLE);

        alertStatus = running ? detection.status() : DriverStatus.IDLE;
        updateAlert();

        var eyes = detection.eyeMetrics();
        boolean measured = live && eyes.trackingValid();
        averageEar.setText(DashboardReadings.ear(measured, eyes.averageEAR()));
        leftEar.setText(DashboardReadings.ear(live && eyes.leftValid(), eyes.leftEAR()));
        rightEar.setText(DashboardReadings.ear(live && eyes.rightValid(), eyes.rightEAR()));
        closureTime.setText(measured ? detection.eyeClosureMillis() + " ms" : UNAVAILABLE);
        blinkCount.setText(running ? Integer.toString(detection.blinkCount()) : UNAVAILABLE);
        warningCount.setText(running ? Integer.toString(detection.warningCount()) : UNAVAILABLE);
        renderFatigue(detection, running, live);

        previewPlaceholder.setText(switch (state) {
            case IDLE -> video ? "Recording ready" : "Camera on standby";
            case COMPLETED -> "Video completed";
            case STARTING -> video ? "Opening video…" : "Opening camera…";
            case STOPPING -> video ? "Closing video…" : "Releasing camera…";
            case FAILED -> video ? "Video unavailable" : "Camera unavailable";
            case RUNNING -> video ? "Waiting for video frames" : "Waiting for camera frames";
        });
        if (stale) {
            previewPlaceholder.setText(video ? "Video unavailable" : "Camera unavailable");
        }
        previewHint.setText(stale && (state == State.RUNNING || state == State.STARTING)
                ? "Stop monitoring and check the selected source." : "");
        var overlay = monitoring.visionSettings();
        boolean advancedOverlay = overlay.trackingDebug() || overlay.denseOverlay() || overlay.irisOverlay() || overlay.phoneOverlay();
        renderPreview(stale || detectionStale && advancedOverlay ? null : snapshot.preview());
    }

    private static void showIndicator(Label label, DashboardReadings.Indicator indicator) {
        label.setText(indicator.label());
        label.pseudoClassStateChanged(AVAILABLE, indicator.tone() == DashboardReadings.Tone.NORMAL);
        label.pseudoClassStateChanged(CAUTION, indicator.tone() == DashboardReadings.Tone.CAUTION);
        label.pseudoClassStateChanged(CRITICAL, indicator.tone() == DashboardReadings.Tone.WARNING);
    }

    private void renderScore(Status status) {
        boolean alert = status == Status.CAUTION || status == Status.WARNING;
        boolean scored = currentAssessment.score().isPresent();
        scoreHeading.setText(alert ? "Driver alertness" : "Fatigue assessment");
        scoreState.setText(alert ? status.title.toUpperCase(Locale.ROOT)
                : scored ? currentAssessment.level().name().replace('_', ' ') : "NO SCORE");
        scoreValue.setText(alert ? (status == Status.WARNING ? "Drowsiness alert" : "Eye closure detected")
                : scored ? String.format(Locale.ROOT, "%.1f / 100", currentAssessment.score().getAsDouble())
                : "Not assessed");
        scoreDetail.setText(alert ? status.detail : status == Status.IDLE
                ? "Start monitoring to collect data." : currentAssessment.level().label());
        scoreGauge.setVisible(!alert && scored);
        scoreGauge.setProgress(currentAssessment.score().orElse(0) / 100);
        assessmentCard.pseudoClassStateChanged(CRITICAL, status == Status.WARNING);
        assessmentCard.pseudoClassStateChanged(CAUTION, status == Status.CAUTION);
        scoreState.pseudoClassStateChanged(AVAILABLE, !alert && scored);
    }

    private void renderInputControls(Snapshot snapshot, boolean running, boolean video) {
        boolean busy = running || snapshot.state() == State.STARTING || snapshot.state() == State.STOPPING;
        boolean collecting = snapshot.calibration().state() == CalibrationService.State.COLLECTING;
        webcamButton.setDisable(busy || !video);
        videoButton.setDisable(busy);
        calibrateButton.setDisable(!running || video || collecting || monitoring.mouthCalibrationStatus().active());
        calibrateButton.setText(switch (snapshot.calibration().state()) {
            case SUCCEEDED -> "Recalibrate";
            case FAILED, CANCELED -> "Retry calibration";
            default -> snapshot.profile().mode() == Mode.CALIBRATED ? "Recalibrate" : "Calibrate";
        });
        cancelCalibration.setVisible(collecting);
        boolean mouthCalibrating = monitoring.mouthCalibrationStatus().active();
        applyDetection.setDisable(collecting || mouthCalibrating || snapshot.state() == State.STOPPING);
        resetDetection.setDisable(collecting || mouthCalibrating || snapshot.state() == State.STOPPING);
        String startText = video ? (snapshot.state() == State.COMPLETED ? "Replay" : "Play video") : "Start";
        startButton.setText(startText);
        startButton.setAccessibleText(video ? startText : "Start Monitoring");
        inputName.setText(video ? snapshot.source().path().getFileName().toString() : "Live webcam");

        var profile = snapshot.profile();
        if (!profile.equals(displayedProfile)) {
            displayedProfile = profile;
            if (profile.mode() == Mode.CALIBRATED) {
                savedCalibration = profile;
            }
            loadDetectionSettings(profile);
        }
        var fatigueSettings = monitoring.manualFatigueSettings();
        if (!fatigueSettings.equals(displayedFatigueSettings)) {
            displayedFatigueSettings = fatigueSettings;
            loadFatigueSettings(fatigueSettings);
        }
        var settings = snapshot.detection().settings();
        settingsClose.setText(String.format(Locale.ROOT, "%.3f", settings.closureThreshold()));
        settingsReopen.setText(String.format(Locale.ROOT, "%.3f", settings.reopeningThreshold()));
        String baseline = profile.mode() == Mode.CALIBRATED
                ? String.format(Locale.ROOT, " · Baseline %.3f", profile.baselineEar()) : "";
        settingsProfile.setText("Active profile · " + modeLabel(profile.mode()) + baseline);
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
