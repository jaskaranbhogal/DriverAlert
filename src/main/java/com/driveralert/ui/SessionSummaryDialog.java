package com.driveralert.ui;

import com.driveralert.capture.InputSource;
import com.driveralert.model.AssessmentEvidence.Indicator;
import com.driveralert.model.AssessmentLevel;
import com.driveralert.model.DistractionSummary;
import com.driveralert.model.SessionSummary;
import java.util.Locale;
import java.util.OptionalLong;
import javafx.geometry.Insets;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.stage.Window;

public final class SessionSummaryDialog {
    private SessionSummaryDialog() {}

    public static void show(Window owner, SessionSummary summary) {
        show(owner, summary, null);
    }

    public static void show(Window owner, SessionSummary summary, DistractionSummary distraction) {
        var dialog = new Dialog<Void>();
        dialog.initOwner(owner);
        dialog.setTitle("DriverAlert · Session summary");
        dialog.setResizable(true);
        var pane = dialog.getDialogPane();
        pane.getStylesheets().add(SessionSummaryDialog.class.getResource("/css/styles.css").toExternalForm());
        pane.getStyleClass().add("session-summary");
        pane.setMinWidth(380);
        pane.getButtonTypes().add(ButtonType.CLOSE);
        pane.setContent(content(summary, distraction));
        dialog.show();
    }

    static ScrollPane content(SessionSummary summary) {
        return content(summary, null);
    }

    static ScrollPane content(SessionSummary summary, DistractionSummary distraction) {
        var profile = summary.profile();
        var thresholds = profile.effective();
        var heading = new Label(summary.source() == InputSource.Type.VIDEO ? "Recorded video" : "Live webcam");
        heading.getStyleClass().add("section-title");
        var thresholdLabel = new Label(String.format(Locale.ROOT, "%s · Close %.3f · Reopen %.3f%s",
                profile.mode(), thresholds.closureThreshold(), thresholds.reopeningThreshold(),
                summary.thresholdsChanged() ? " · Detection settings changed during this session" : ""));
        thresholdLabel.getStyleClass().add("muted");
        thresholdLabel.setWrapText(true);
        var grid = metricGrid();
        add(grid, "Session time", duration(OptionalLong.of(summary.wallMillis())));
        if (summary.source() == InputSource.Type.VIDEO) {
            add(grid, summary.estimatedMediaTiming() ? "Media span (estimated)" : "Media analyzed",
                    duration(summary.mediaMillis()));
        }
        add(grid, "Blinks", Integer.toString(summary.blinks()));
        add(grid, "Cautions", Integer.toString(summary.cautions()));
        add(grid, "Warnings", Integer.toString(summary.warnings()));
        add(grid, "Longest closure", duration(summary.longestClosureMillis()));
        add(grid, "Average FPS", Double.isFinite(summary.averageFps())
                ? String.format(Locale.ROOT, "%.1f fps", summary.averageFps()) : DashboardReadings.UNAVAILABLE);
        add(grid, "Tracking coverage", Double.isFinite(summary.trackingCoverage())
                ? String.format(Locale.ROOT, "%.1f%%", summary.trackingCoverage() * 100) : DashboardReadings.UNAVAILABLE);
        add(grid, "Valid tracking", duration(summary.validTrackingMillis()));
        add(grid, "Unavailable tracking", duration(summary.unavailableTrackingMillis()));
        var fatigue = summary.fatigue();
        var events = fatigue.eyeEvents();
        var advanced = metricGrid();
        add(advanced, "Potential yawns", Integer.toString(fatigue.potentialYawns()));
        add(advanced, "Longest mouth opening", duration(fatigue.longestMouthOpeningMillis()));
        add(advanced, "Avg. completed blink", duration(events.averageBlinkMillis()));
        add(advanced, "Longest completed blink", duration(events.longestBlinkMillis()));
        add(advanced, "Last completed blink", duration(events.lastCompletedBlinkMillis()));
        add(advanced, "Extended closures", Integer.toString(events.extendedClosures()));
        add(advanced, "Avg. completed closure", duration(events.averageCompletedClosureMillis()));
        add(advanced, "Last completed closure", duration(events.lastCompletedClosureMillis()));
        add(advanced, "Longest observed closure", duration(events.longestObservedClosureMillis()));
        add(advanced, "Session-wide eye closure",
                DashboardReadings.metric(true, fatigue.sessionEyeClosurePercent(), "%.1f%%"));
        add(advanced, "Eye coverage", DashboardReadings.metric(true, fatigue.eyeCoverage() * 100, "%.1f%%"));
        add(advanced, "Mouth coverage", DashboardReadings.metric(true, fatigue.mouthCoverage() * 100, "%.1f%%"));
        var fatigueHeading = new Label("Session fatigue indicators");
        fatigueHeading.getStyleClass().add("section-title");
        var pose = summary.pose();
        var poseHeading = new Label("Head pose and orientation");
        poseHeading.getStyleClass().add("section-title");
        var poseGrid = metricGrid();
        add(poseGrid, "Potential nods", Integer.toString(pose.potentialNods()));
        add(poseGrid, "Sustained events", Integer.toString(pose.sustainedEvents()));
        add(poseGrid, "Sustained head turns", Integer.toString(pose.sustainedHeadTurns()));
        add(poseGrid, "Left turns", Integer.toString(pose.leftTurns()));
        add(poseGrid, "Right turns", Integer.toString(pose.rightTurns()));
        add(poseGrid, "Longest sustained pose", duration(pose.longestSustainedMillis()));
        var maxima = pose.maximumAbsoluteAngles().orElse(null);
        add(poseGrid, "Max. absolute pitch", angle(maxima == null ? Double.NaN : maxima.pitch()));
        add(poseGrid, "Max. absolute yaw", angle(maxima == null ? Double.NaN : maxima.yaw()));
        add(poseGrid, "Max. absolute roll", angle(maxima == null ? Double.NaN : maxima.roll()));
        add(poseGrid, "Valid pose tracking", duration(pose.validPoseMillis()));
        add(poseGrid, "Pose coverage", DashboardReadings.metric(true, pose.coverage() * 100, "%.1f%%"));
        add(poseGrid, "Non-neutral time", duration(pose.nonNeutralMillis()));
        add(poseGrid, "Non-neutral time (%)", DashboardReadings.metric(true, pose.nonNeutralPercent(), "%.1f%%"));
        String neutral = switch (pose.calibration().state()) {
            case SUCCEEDED -> "Calibrated";
            case FAILED -> "Attempt failed";
            case CANCELED, COLLECTING -> "Attempt canceled";
            case IDLE -> "Default";
        };
        add(poseGrid, "Neutral pose", pose.calibration().neutral().isPresent()
                && pose.calibration().state() != com.driveralert.model.PoseCalibrationResult.State.SUCCEEDED
                ? neutral + " · Prior active" : neutral);
        var assessment = summary.assessment();
        var assessmentHeading = new Label("Experimental fatigue assessment");
        assessmentHeading.getStyleClass().add("section-title");
        var assessmentGrid = metricGrid();
        add(assessmentGrid, "Average available score", DashboardReadings.metric(true,
                assessment.averageScore().orElse(Double.NaN), "%.1f / 100"));
        add(assessmentGrid, "Maximum available score", DashboardReadings.metric(true,
                assessment.maximumScore().orElse(Double.NaN), "%.1f / 100"));
        add(assessmentGrid, "Full assessment coverage", DashboardReadings.metric(true,
                assessment.fullCoverage() * 100, "%.1f%%"));
        add(assessmentGrid, "Combined notifications", Integer.toString(assessment.combinedNotifications()));
        add(assessmentGrid, "Direct EAR warnings", Integer.toString(assessment.directEarWarnings()));
        add(assessmentGrid, "Insufficient evidence time", duration(OptionalLong.of(assessment.insufficientMillis())));
        for (var level : AssessmentLevel.values()) {
            if (level != AssessmentLevel.IDLE && level != AssessmentLevel.INSUFFICIENT_DATA) {
                add(assessmentGrid, level.label(), duration(OptionalLong.of(assessment.levelMillis().getOrDefault(level, 0L))));
            }
        }
        var dominant = assessment.dominantIndicators().stream().map(Indicator::label)
                .collect(java.util.stream.Collectors.joining(", "));
        add(assessmentGrid, "Dominant contributions", dominant.isEmpty() ? DashboardReadings.UNAVAILABLE : dominant);
        var configuration = new Label(configuration(summary));
        configuration.setWrapText(true);
        configuration.getStyleClass().add("muted");
        var content = new VBox(16, heading, thresholdLabel, grid, fatigueHeading, advanced, poseHeading, poseGrid,
                assessmentHeading, assessmentGrid, configuration);
        var visionHeading = new Label("Vision and distraction");
        visionHeading.getStyleClass().add("section-title");
        var visionGrid = metricGrid();
        if (distraction == null) {
            add(visionGrid, "Historical measures", "Unavailable");
        } else {
            add(visionGrid, "Vision provider", distraction.provider() == null ? "Unavailable" : distraction.provider());
            add(visionGrid, "Face model version", distraction.modelVersion());
            add(visionGrid, "Phone model version", distraction.phoneModelVersion() == null
                    ? "Unavailable" : distraction.phoneModelVersion());
            add(visionGrid, "Gaze calibration", distraction.gazeCalibration().state().name());
            add(visionGrid, "Gaze coverage", coverage(distraction.gazeCoverage()));
            add(visionGrid, "Object coverage", coverage(distraction.objectCoverage()));
            add(visionGrid, "Full score coverage", coverage(distraction.fullCoverage()));
            add(visionGrid, "Mean distraction score", number(distraction.averageScore(), "%.1f / 100"));
            add(visionGrid, "Peak distraction score", number(distraction.maximumScore(), "%.1f / 100"));
            add(visionGrid, "Gaze-away events", Integer.toString(distraction.gazeEvents()));
            add(visionGrid, "Downward gaze events", Integer.toString(distraction.downEvents()));
            add(visionGrid, "Orientation events", Integer.toString(distraction.orientationEvents()));
            add(visionGrid, "Positive phone observations", Integer.toString(distraction.phoneObservations()));
            add(visionGrid, "Sustained phone episodes", Integer.toString(distraction.phoneEvents()));
            add(visionGrid, "Potential phone-related events", Integer.toString(distraction.relatedEvents()));
            add(visionGrid, "Distraction warnings", Integer.toString(distraction.warnings()));
            add(visionGrid, "Face processing mean", number(distraction.meanFaceMillis(), "%.1f ms"));
            add(visionGrid, "Object inference mean", number(distraction.meanObjectMillis(), "%.1f ms"));
        }
        content.getChildren().addAll(visionHeading, visionGrid);
        content.setPadding(new Insets(18));
        content.getStyleClass().add("summary-content");
        var scroll = new ScrollPane(content);
        scroll.getStyleClass().add("summary-scroll");
        scroll.setFitToWidth(true);
        scroll.setPrefViewportWidth(510);
        scroll.setPrefViewportHeight(440);
        scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        return scroll;
    }

    private static String coverage(Double value) {
        return number(value == null ? null : value * 100, "%.1f%%");
    }

    private static String number(Double value, String format) {
        return value == null ? "Unavailable" : DashboardReadings.metric(true, value, format);
    }

    private static String configuration(SessionSummary summary) {
        var stats = summary.assessment();
        var settings = stats.settings();
        var weights = settings.weights();
        return String.format(Locale.ROOT,
                "%s%nWeights (closure, rolling closure, yawns, blinks, nods) · %s / %s / %s / %s / %s%n"
                        + "Window %d ms · Minimum valid %d ms and %s%% coverage%n"
                        + "Bands %s / %s / %s · Recovery margin %s points%n"
                        + "Escalation %d ms · Recovery %d ms · Cooldown %d ms%n"
                        + "Notifications %s · Combined audio %s",
                stats.settingsChanged() ? "Final configuration · Settings changed during the session" : "Session configuration",
                weights.sustained(), weights.rolling(), weights.yawns(), weights.blinks(), weights.nods(),
                settings.windowMillis(), settings.minimumValidMillis(), settings.minimumCoverage() * 100,
                settings.elevatedThreshold(), settings.highThreshold(), settings.criticalThreshold(),
                settings.recoveryMargin(), settings.escalationMillis(), settings.recoveryMillis(),
                settings.notificationCooldownMillis(), settings.notifyHigh() ? "High and Critical" : "Critical only",
                settings.combinedAudio() ? "On" : "Off");
    }

    private static GridPane metricGrid() {
        var grid = new GridPane(8, 8);
        for (int column = 0; column < 3; column++) {
            var constraints = new ColumnConstraints();
            constraints.setPercentWidth(100.0 / 3);
            grid.getColumnConstraints().add(constraints);
        }
        return grid;
    }

    private static void add(GridPane grid, String name, String value) {
        int index = grid.getChildren().size();
        var title = new Label(name);
        title.getStyleClass().add("metric-label");
        title.setWrapText(true);
        title.setMinHeight(Region.USE_PREF_SIZE);
        var metric = new Label(value);
        metric.getStyleClass().add("metric-value");
        metric.setWrapText(true);
        metric.setMinHeight(Region.USE_PREF_SIZE);
        var card = new VBox(title, metric);
        card.getStyleClass().add("metric");
        card.setMinWidth(0);
        grid.add(card, index % 3, index / 3);
    }

    private static String angle(double value) {
        return DashboardReadings.metric(true, value, "%.1f°");
    }

    private static String duration(OptionalLong millis) {
        return millis.isEmpty() ? DashboardReadings.UNAVAILABLE
                : String.format(Locale.ROOT, "%.2f s", millis.getAsLong() / 1_000.0);
    }
}
