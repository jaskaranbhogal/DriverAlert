package com.driveralert.ui;

import com.driveralert.model.DistractionReading;
import com.driveralert.model.VisionStatus;
import java.util.Locale;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressBar;
import javafx.scene.control.TitledPane;
import javafx.scene.layout.VBox;

public final class DistractionPanel extends TitledPane {
    private final Label technical = info();
    private final Label models = info();
    private final Label details = info();
    private final Label evidence = info();
    private final Label events = info();
    private final ProgressBar score = new ProgressBar();
    public DistractionPanel() {
        setText("Distraction indicators");
        setExpanded(false);
        getStyleClass().add("assessment-panel");
        score.setMaxWidth(Double.MAX_VALUE);
        score.setAccessibleText("Experimental distraction score");
        score.managedProperty().bind(score.visibleProperty());
        for (var row : new Label[] {models, technical}) row.managedProperty().bind(row.visibleProperty());
        setDiagnostics(false);
        setContent(new VBox(8, details, score, evidence, events, models, technical));
    }

    public void setDiagnostics(boolean enabled) {
        models.setVisible(enabled);
        technical.setVisible(enabled);
    }

    public void show(VisionStatus vision, DistractionReading reading, boolean running) {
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
