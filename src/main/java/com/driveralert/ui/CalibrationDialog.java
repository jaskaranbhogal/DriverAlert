package com.driveralert.ui;

import com.driveralert.calibration.CalibrationProfile.Step;
import com.driveralert.calibration.CalibrationWizard.State;
import com.driveralert.calibration.CalibrationWizard.Status;
import com.driveralert.service.MonitoringService;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressBar;
import javafx.scene.image.ImageView;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import javafx.stage.Window;

public final class CalibrationDialog extends Dialog<Void> {
    private final MonitoringService service;
    private final Label instruction = new Label();
    private final Label quality = new Label();
    private final Label summary = new Label();
    private final ProgressBar progress = new ProgressBar();
    private final Button capture = new Button("Capture");
    private final Button next = new Button("Next");
    private final Button skip = new Button("Skip");
    private final Button close;

    public CalibrationDialog(Window owner, ImageView cameraPreview, MonitoringService service, Step individual) {
        this.service = service;
        initOwner(owner);
        setTitle(individual == null ? "Guided calibration" : individual.label() + " calibration");
        var pane = getDialogPane();
        pane.setPrefWidth(480);
        pane.getStylesheets().addAll(owner.getScene().getStylesheets());
        pane.getButtonTypes().add(ButtonType.CANCEL);
        close = (Button) pane.lookupButton(ButtonType.CANCEL);
        var preview = new ImageView();
        preview.setPreserveRatio(true);
        preview.setFitWidth(432);
        preview.setFitHeight(260);
        preview.setAccessibleText("Live calibration preview");
        preview.imageProperty().bind(cameraPreview.imageProperty());
        instruction.setWrapText(true);
        summary.setWrapText(true);
        progress.setMaxWidth(Double.MAX_VALUE);
        progress.setAccessibleText("Calibration capture progress");
        capture.setOnAction(event -> { service.captureCalibration(); refresh(); });
        next.setOnAction(event -> { service.nextCalibration(); refresh(); });
        skip.setOnAction(event -> { service.skipCalibration(); refresh(); });
        pane.setContent(new VBox(10, preview, instruction, quality, progress,
                new HBox(8, capture, next, skip), summary));
        setOnHiding(event -> {
            service.cancelCalibration();
            preview.imageProperty().unbind();
        });
        refresh();
    }

    public void refresh() {
        Status status = service.calibrationStatus();
        if (status == null) return;
        var state = status.state();
        String heading = !status.active() ? "Calibration summary" : status.step().label();
        if (status.active() && status.total() > 1) {
            heading = "Step " + status.position() + " of " + status.total() + " · " + heading;
        }
        setHeaderText(heading);
        instruction.setText(status.instruction());
        boolean observing = state == State.READY || state == State.CAPTURING;
        quality.setText(observing && status.tracking() && !service.latest().isStale(System.nanoTime())
                ? "Tracking usable" : "Waiting for usable tracking");
        quality.setVisible(observing);
        quality.setManaged(observing);
        progress.setProgress(status.progress());
        progress.setVisible(status.active() && state != State.UNSUPPORTED);
        progress.setManaged(progress.isVisible());
        capture.setText(state == State.FAILED ? "Retry" : "Capture");
        capture.setDisable(state == State.CAPTURING);
        capture.setVisible(observing || state == State.FAILED);
        capture.setManaged(capture.isVisible());
        next.setText(status.position() == status.total() ? "Finish" : "Next");
        next.setVisible(state == State.SUCCEEDED || state == State.UNSUPPORTED);
        next.setManaged(next.isVisible());
        skip.setVisible(status.active() && !next.isVisible());
        skip.setManaged(skip.isVisible());
        close.setText(status.active() ? "Cancel calibration" : "Close");
        summary.setVisible(!status.active());
        summary.setManaged(summary.isVisible());
        if (!status.active()) {
            var outcomes = new java.util.StringJoiner("\n");
            for (Step step : Step.values()) {
                var outcome = status.outcomes().get(step);
                if (outcome != null) {
                    outcomes.add(step.label() + " · " + switch (outcome) {
                        case CALIBRATED -> "Calibrated";
                        case SKIPPED -> "Skipped";
                        case UNAVAILABLE -> "Unavailable";
                    });
                }
            }
            summary.setText(outcomes.toString().isEmpty() ? "No new calibrations." : outcomes.toString());
        }
    }
}
