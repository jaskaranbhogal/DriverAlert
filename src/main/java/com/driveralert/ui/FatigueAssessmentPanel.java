package com.driveralert.ui;

import com.driveralert.model.AssessmentEvidence;
import com.driveralert.model.AssessmentEvidence.Indicator;
import com.driveralert.model.AssessmentLevel;
import com.driveralert.model.FatigueAssessment;
import java.util.EnumMap;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;
import javafx.geometry.Pos;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressBar;
import javafx.scene.control.TitledPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

public final class FatigueAssessmentPanel extends TitledPane {
    private final Label score = new Label();
    private final Label available = new Label();
    private final Label reasons = new Label();
    private final Label notification = new Label();
    private final ProgressBar gauge = new ProgressBar(0);
    private final Map<Indicator, EvidenceRow> rows = new EnumMap<>(Indicator.class);

    public FatigueAssessmentPanel() {
        setText("Fatigue assessment");
        setExpanded(false);
        getStyleClass().add("assessment-panel");
        score.getStyleClass().add("metric-value");
        gauge.setMaxWidth(Double.MAX_VALUE);
        gauge.setAccessibleText("Experimental fatigue score out of 100");
        gauge.managedProperty().bind(gauge.visibleProperty());
        var caption = new Label("Experimental indicators");
        caption.getStyleClass().add("muted");
        var heading = new HBox(10, score, caption);
        heading.setAlignment(Pos.BASELINE_LEFT);
        var content = new VBox(9, heading, gauge, available, notification, reasons);
        for (var info : new Label[] {available, reasons, notification}) {
            info.setWrapText(true);
            info.getStyleClass().add("muted");
            info.managedProperty().bind(info.visibleProperty());
        }
        for (var indicator : Indicator.values()) {
            var row = new EvidenceRow(indicator);
            rows.put(indicator, row);
            content.getChildren().add(row.content);
        }
        setContent(content);
    }

    public void update(FatigueAssessment assessment) {
        var level = assessment.level();
        boolean full = assessment.score().isPresent();
        double points = assessment.score().orElse(0);
        var title = full ? String.format(Locale.ROOT, "Fatigue assessment · %.1f / 100", points) : "Fatigue assessment";
        setText(level == AssessmentLevel.IDLE ? title : title + " · " + level.label());
        score.setText(full ? String.format(Locale.ROOT, "%.1f / 100", points) : "Full score unavailable");
        gauge.setVisible(full);
        gauge.setProgress(points / 100);
        available.setText(full ? "All configured scoring weight available" : String.format(Locale.ROOT,
                "%.1f / 100 indicator weight available · Possible range %.1f–%.1f",
                assessment.availableWeight(), assessment.observedPoints(), assessment.possibleMaximum()));
        available.setVisible(level != AssessmentLevel.IDLE && level != AssessmentLevel.CALIBRATING);

        var explanation = assessment.reasons().stream().map(FatigueAssessment.Reason::message)
                .collect(Collectors.joining(" "));
        var strongest = assessment.evidence().stream().filter(item -> item.available() && item.points() > 0)
                .sorted(java.util.Comparator.comparingDouble(AssessmentEvidence::points).reversed())
                .limit(2).map(item -> item.indicator().label()).collect(Collectors.joining(", "));
        if (!strongest.isEmpty()) {
            explanation = (explanation + " Largest contributions come from " + strongest + ".").strip();
        }
        reasons.setText(explanation);
        reasons.setVisible(!explanation.isEmpty());
        notification.setText(assessment.notificationActive() ? "Combined assessment notification active"
                : String.format(Locale.ROOT, "Combined notification episodes %d", assessment.notifications()));
        notification.setVisible(assessment.notifications() > 0);
        rows.values().forEach(row -> row.content.setVisible(false));
        assessment.evidence().forEach(item -> rows.get(item.indicator()).update(item));
    }

    private static final class EvidenceRow {
        private final VBox content;
        private final ProgressBar bar = new ProgressBar(0);
        private final Label contribution = new Label();
        private final Label details = new Label();

        EvidenceRow(Indicator indicator) {
            var name = new Label(indicator.label());
            name.getStyleClass().add("metric-label");
            var line = new HBox(7, name, bar, contribution);
            line.setAlignment(Pos.CENTER_LEFT);
            bar.setAccessibleText(indicator.label() + " contribution");
            bar.setMaxWidth(Double.MAX_VALUE);
            HBox.setHgrow(bar, Priority.ALWAYS);
            contribution.getStyleClass().add("metric-label");
            details.getStyleClass().add("muted");
            details.setWrapText(true);
            details.managedProperty().bind(details.visibleProperty());
            content = new VBox(3, line, details);
            content.getStyleClass().add("assessment-evidence");
            content.managedProperty().bind(content.visibleProperty());
        }

        void update(AssessmentEvidence item) {
            content.setVisible(true);
            bar.setProgress(item.available() ? item.points() / item.weight() : 0);
            bar.setOpacity(item.available() ? 1 : .35);
            contribution.setText(item.available()
                    ? String.format(Locale.ROOT, "%.1f / %.1f", item.points(), item.weight())
                    : String.format(Locale.ROOT, "— / %.1f", item.weight()));
            String detail = switch (item.availability()) {
                case DISABLED -> "Disabled by weight";
                case TRACKING_UNAVAILABLE -> "Tracking unavailable";
                case INSUFFICIENT_COVERAGE -> "Insufficient reliable observations";
                case AVAILABLE -> item.measurements().stream().filter(m -> Double.isFinite(m.value()))
                        .map(m -> String.format(Locale.ROOT, "%s %.1f %s", m.label(), m.value(), m.unit()).strip())
                        .collect(Collectors.joining(" · "));
            };
            if (Double.isFinite(item.coverage()) && item.availability() != AssessmentEvidence.Availability.DISABLED) {
                detail += String.format(Locale.ROOT, " · %.0f%% covered", item.coverage() * 100);
            }
            details.setText(detail);
            details.setVisible(!detail.isEmpty());
        }
    }
}
