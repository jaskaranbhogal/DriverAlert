package com.driveralert.ui;

import com.driveralert.model.HeadPoseMetrics;
import java.util.Locale;
import javafx.scene.control.Label;
import javafx.scene.control.TitledPane;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;

import static com.driveralert.ui.DashboardReadings.UNAVAILABLE;

public final class HeadPosePanel extends TitledPane {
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
    public HeadPosePanel() {
        setText("Head pose");
        getStyleClass().add("pose-panel");
        setExpanded(false);
        angles = new HBox(7, card("Pitch", pitch, PoseOverlay.X), card("Yaw", yaw, PoseOverlay.Y),
                card("Roll", roll, PoseOverlay.Z));
        orientation.setWrapText(true);
        counts.setWrapText(true);
        orientationTotals.setWrapText(true);
        orientationTotals.getStyleClass().add("muted");
        quality.getStyleClass().add("muted");
        quality.managedProperty().bind(quality.visibleProperty());
        quality.setVisible(false);
        setContent(new VBox(8, angles, orientation, quality, counts, orientationTotals));
    }

    public void setDiagnostics(boolean enabled) {
        if (diagnostic == enabled) return;
        diagnostic = enabled;
        quality.setVisible(enabled);
        if (enabled) Tooltip.install(angles, raw);
        else Tooltip.uninstall(angles, raw);
    }

    public void update(HeadPoseMetrics pose, boolean running) {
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
