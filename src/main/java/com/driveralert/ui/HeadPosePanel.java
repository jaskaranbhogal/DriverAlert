package com.driveralert.ui;

import com.driveralert.model.HeadPoseMetrics;
import com.driveralert.model.PoseCalibrationResult.State;
import com.driveralert.service.MonitoringService;
import java.util.Locale;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressBar;
import javafx.scene.control.TitledPane;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;

import static com.driveralert.ui.DashboardReadings.UNAVAILABLE;

public final class HeadPosePanel extends TitledPane {
    private final VBox calibrationControls = new VBox(6);
    private final HBox angles;
    private boolean diagnostic;
    private final Label pitch = new Label();
    private final Label yaw = new Label();
    private final Label roll = new Label();
    private final Tooltip raw = new Tooltip();
    private final Label orientation = new Label();
    private final Label quality = new Label();
    private final Label counts = new Label();
    private final Label orientationTotals = new Label();
    private final Label calibration = new Label();
    private final ProgressBar progressBar = new ProgressBar();
    private final Button calibrate = new Button("Calibrate neutral");
    private final Button cancel = new Button("Cancel");
    private final Button reset = new Button("Reset neutral");

    public HeadPosePanel() {
        setText("Head pose");
        getStyleClass().add("pose-panel");
        setExpanded(false);
        angles = new HBox(7, card("Pitch", pitch, PoseOverlay.X), card("Yaw", yaw, PoseOverlay.Y),
                card("Roll", roll, PoseOverlay.Z));
        var controls = new FlowPane(7, 7, calibrate, cancel, reset, progressBar);
        controls.setAlignment(Pos.CENTER_LEFT);
        calibration.setWrapText(true);
        orientation.setWrapText(true);
        counts.setWrapText(true);
        orientationTotals.setWrapText(true);
        orientationTotals.getStyleClass().add("muted");
        quality.getStyleClass().add("muted");
        calibration.getStyleClass().add("muted");
        progressBar.setAccessibleText("Neutral pose calibration progress");
        progressBar.setPrefWidth(95);
        for (var node : new javafx.scene.Node[] {cancel, reset, progressBar, calibration}) {
            node.managedProperty().bind(node.visibleProperty());
        }
        quality.managedProperty().bind(quality.visibleProperty());
        quality.setVisible(false);
        calibrationControls.getChildren().addAll(controls, calibration);
        setContent(new VBox(8, angles, orientation, quality, counts, orientationTotals));
    }

    public VBox calibrationControls() { return calibrationControls; }

    public void setDiagnostics(boolean enabled) {
        if (diagnostic == enabled) return;
        diagnostic = enabled;
        quality.setVisible(enabled);
        if (enabled) Tooltip.install(angles, raw);
        else Tooltip.uninstall(angles, raw);
    }

    public void connect(MonitoringService service) {
        calibrate.setOnAction(event -> service.calibratePose());
        cancel.setOnAction(event -> service.cancelPoseCalibration());
        reset.setOnAction(event -> service.resetPoseNeutral());
    }

    public void update(HeadPoseMetrics pose, boolean running, boolean video) {
        var relative = pose.relative().orElse(null);
        pitch.setText(relative == null ? UNAVAILABLE : degrees(relative.pitch()));
        yaw.setText(relative == null ? UNAVAILABLE : degrees(relative.yaw()));
        roll.setText(relative == null ? UNAVAILABLE : degrees(relative.roll()));
        raw.setText(pose.estimate().map(estimate -> String.format(Locale.ROOT,
                "Raw angles · Pitch %s · Yaw %s · Roll %s", degrees(estimate.angles().pitch()),
                degrees(estimate.angles().yaw()), degrees(estimate.angles().roll()))).orElse("Raw pose unavailable"));

        String direction = switch (pose.orientation()) {
            case UNAVAILABLE -> "Orientation unavailable";
            case NEUTRAL -> "Near neutral";
            case HEAD_TURNED_LEFT -> "Head turned left";
            case HEAD_TURNED_RIGHT -> "Head turned right";
            case HEAD_DOWN -> "Head down";
            case HEAD_UP -> "Head up";
            case HEAD_TILTED -> "Head tilted";
        };
        setText(pose.sustained() ? "Head pose · " + direction + " · Sustained" : "Head pose");
        orientation.setText(pose.sustained() ? String.format(Locale.ROOT,
                "%s · Sustained %.1f s · Potential distraction", direction, pose.currentOrientationMillis() / 1000.0)
                : direction);
        quality.setText(pose.estimate().map(estimate -> String.format(Locale.ROOT, "Pose tracked · Fit error %.1f%% of eye span",
                estimate.normalizedError() * 100)).orElse("Pose tracking unavailable"));
        String eventCounts = running ? String.format(Locale.ROOT, "Potential nods %d · Sustained events %d",
                pose.potentialNods(), pose.sustainedEvents()) : "Potential nods — · Sustained events —";
        counts.setText(eventCounts + pose.lastNod().map(nod -> String.format(Locale.ROOT,
                " · Last nod %.2f s, peak %.1f°", nod.durationMillis() / 1000.0, nod.peakPitchDegrees())).orElse(""));

        orientationTotals.setText(String.format(Locale.ROOT, "Sustained head turns %s · Non-neutral time %s",
                running ? Integer.toString(pose.sustainedHeadTurns()) : UNAVAILABLE,
                DashboardReadings.metric(running, pose.nonNeutralPercent(), "%.1f%%")));
        var progress = pose.calibration();
        boolean collecting = progress.state() == State.COLLECTING;
        calibrate.setDisable(!running || video || collecting);
        calibrate.setText(switch (progress.state()) {
            case FAILED, CANCELED -> "Retry neutral calibration";
            case SUCCEEDED -> "Recalibrate neutral";
            default -> "Calibrate neutral";
        });
        cancel.setVisible(collecting);
        reset.setVisible(!collecting && progress.state() != State.IDLE);
        progressBar.setVisible(collecting);
        progressBar.setProgress(progress.fraction());
        calibration.setVisible(progress.state() != State.IDLE);
        calibration.setText(switch (progress.state()) {
            case IDLE -> "";
            case COLLECTING -> "Face forward and hold still · " + progress.samples() + " samples";
            case SUCCEEDED -> "Personalized neutral pose active";
            case FAILED -> "Too little stable pose tracking. Face forward in even light and retry."
                    + (progress.neutral().isPresent() ? " Previous baseline active." : "");
            case CANCELED -> "Neutral calibration canceled."
                    + (progress.neutral().isPresent() ? " Previous baseline active." : "");
        });
    }

    private static VBox card(String name, Label value, Color color) {
        var title = new Label(name);
        title.getStyleClass().add("metric-label");
        setAxisColor(title, color);
        value.getStyleClass().add("metric-value");
        var card = new VBox(title, value);
        card.getStyleClass().add("metric");
        card.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(card, Priority.ALWAYS);
        return card;
    }

    static String degrees(double value) {
        return String.format(Locale.ROOT, "%+.1f°", value);
    }

    public static HBox legend(String x, String y, String z) {
        return new HBox(8, legendLabel(x, PoseOverlay.X), legendLabel(y, PoseOverlay.Y), legendLabel(z, PoseOverlay.Z));
    }

    private static Label legendLabel(String text, Color color) {
        var label = new Label(text);
        setAxisColor(label, color);
        return label;
    }

    private static void setAxisColor(Label label, Color color) {
        label.setStyle("-fx-text-fill: #" + color.toString().substring(2));
    }
}
