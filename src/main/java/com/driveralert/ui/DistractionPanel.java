package com.driveralert.ui;

import com.driveralert.detection.GazeTracker;
import com.driveralert.model.DistractionReading;
import com.driveralert.model.GazeReading;
import com.driveralert.model.VisionStatus;
import com.driveralert.service.MonitoringService;
import java.util.Locale;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressBar;
import javafx.scene.control.TitledPane;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.VBox;

public final class DistractionPanel extends TitledPane {
    private final VBox calibrationControls = new VBox(6);
    private final Label technical = info();
    private final Label models = info();
    private final Label details = info();
    private final Label evidence = info();
    private final Label events = info();
    private final Label calibration = info();
    private final ProgressBar score = new ProgressBar();
    private final Button calibrate = new Button("Calibrate gaze");
    private final Button cancel = new Button("Cancel");
    private final Button reset = new Button("Reset neutral");

    public DistractionPanel() {
        setText("Distraction indicators");
        setExpanded(false);
        getStyleClass().add("assessment-panel");
        score.setMaxWidth(Double.MAX_VALUE);
        score.setAccessibleText("Experimental distraction score");
        score.managedProperty().bind(score.visibleProperty());
        calibrationControls.getChildren().addAll(new FlowPane(6, 6, calibrate, cancel, reset), calibration);
        for (var row : new Label[] {models, technical}) row.managedProperty().bind(row.visibleProperty());
        setDiagnostics(false);
        setContent(new VBox(8, details, score, evidence, events, models, technical));
    }

    public VBox calibrationControls() { return calibrationControls; }

    public void setDiagnostics(boolean enabled) {
        models.setVisible(enabled);
        technical.setVisible(enabled);
    }

    public void connect(MonitoringService service) {
        calibrate.setOnAction(event -> service.calibrateGaze(GazeTracker.Action.START));
        cancel.setOnAction(event -> service.calibrateGaze(GazeTracker.Action.CANCEL));
        reset.setOnAction(event -> service.calibrateGaze(GazeTracker.Action.RESET));
    }

    public void show(VisionStatus vision, DistractionReading reading, boolean running, boolean video) {
        String label = reading.state().name().toLowerCase(Locale.ROOT).replace('_', ' ');
        setText(running ? "Distraction · " + label : "Distraction indicators");
        models.setText(vision.detail() + " · Modern models " + (vision.modernInstalled() ? "installed" : "missing")
                + " · Phone model " + (vision.phoneReady() ? "ready" : vision.phoneInstalled() ? "installed" : "missing"));
        details.setText(String.format(Locale.ROOT, "Gaze %s · Away %.1f s%nPhone %s",
                reading.gaze().direction().name().toLowerCase(Locale.ROOT), reading.gazeMillis() / 1000.0,
                reading.phone().name().toLowerCase(Locale.ROOT).replace('_', ' ')));
        technical.setText(String.format(Locale.ROOT, "Face quality %s · Gaze quality %s · Phone confidence %s",
                percent(vision.quality()), percent(reading.gaze().quality()),
                percent(reading.phoneConfidence() == null ? Double.NaN : reading.phoneConfidence())));
        score.setVisible(reading.score() != null);
        score.setProgress(reading.score() == null ? 0 : reading.score() / 100);
        evidence.setText(String.format(Locale.ROOT, "%s · Available weight %.0f / 100%n"
                        + "Gaze %.1f · Orientation %.1f · Phone-related %.1f points%n"
                        + "Gaze coverage %s · Object coverage %s",
                reading.score() == null ? "Full score unavailable" : String.format(Locale.ROOT, "%.1f / 100", reading.score()),
                reading.availableWeight(), reading.gazePoints(), reading.orientationPoints(), reading.phonePoints(),
                percent(reading.gazeCoverage()), percent(reading.objectCoverage())));
        events.setText(String.format(Locale.ROOT, "Away %d · Down %d · Head %d · Sustained phone %d · Phone-related %d · Warnings %d",
                reading.gazeEvents(), reading.downEvents(), reading.orientationEvents(), reading.phoneEvents(),
                reading.relatedEvents(), reading.warnings()));
        var neutral = reading.gaze().calibration();
        boolean collecting = neutral.state() == GazeReading.CalibrationState.COLLECTING;
        calibration.setText("Gaze calibration · " + neutral.state().name().toLowerCase(Locale.ROOT)
                + (collecting ? " · " + percent(neutral.progress()) : "")
                + (reading.gaze().compensated() ? " · Pose correction active" : ""));
        boolean enabled = running && !video && vision.active() == com.driveralert.model.VisionSettings.Provider.MODERN;
        calibrate.setDisable(!enabled || collecting);
        cancel.setDisable(!enabled || !collecting);
        reset.setDisable(!enabled || collecting);
    }

    private static Label info() {
        var label = new Label();
        label.setWrapText(true);
        return label;
    }

    private static String percent(double value) {
        return DashboardReadings.metric(true, value * 100, "%.0f%%");
    }
}
