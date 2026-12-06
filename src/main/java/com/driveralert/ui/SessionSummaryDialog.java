package com.driveralert.ui;

import com.driveralert.capture.InputSource;
import com.driveralert.model.SessionSummary;
import java.util.Locale;
import java.util.OptionalLong;
import javafx.geometry.Insets;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.VBox;
import javafx.stage.Window;

public final class SessionSummaryDialog {
    private SessionSummaryDialog() {}

    public static void show(Window owner, SessionSummary summary) {
        var dialog = new Dialog<Void>();
        dialog.initOwner(owner);
        dialog.setTitle("DriverAlert · Session summary");
        var pane = dialog.getDialogPane();
        pane.getStylesheets().add(SessionSummaryDialog.class.getResource("/css/styles.css").toExternalForm());
        pane.getStyleClass().add("summary-dialog");
        pane.getButtonTypes().add(ButtonType.CLOSE);

        var profile = summary.profile();
        var thresholds = profile.effective();
        var heading = new Label(summary.source() == InputSource.Type.VIDEO ? "Recorded video" : "Live webcam");
        heading.getStyleClass().add("section-title");
        var thresholdLabel = new Label(String.format(Locale.ROOT, "%s · Close %.3f · Reopen %.3f%s",
                profile.mode(), thresholds.closureThreshold(), thresholds.reopeningThreshold(),
                summary.thresholdsChanged() ? " · Detection settings changed during this session" : ""));
        thresholdLabel.getStyleClass().add("muted");
        thresholdLabel.setWrapText(true);
        var grid = new GridPane(8, 8);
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
        var content = new VBox(12, heading, thresholdLabel, grid);
        content.setPadding(new Insets(12));
        pane.setContent(content);
        dialog.show();
    }

    private static void add(GridPane grid, String name, String value) {
        int index = grid.getChildren().size();
        var title = new Label(name);
        title.getStyleClass().add("metric-label");
        var metric = new Label(value);
        metric.getStyleClass().add("metric-value");
        var card = new VBox(title, metric);
        card.getStyleClass().add("metric");
        card.setMinWidth(126);
        grid.add(card, index % 3, index / 3);
    }

    private static String duration(OptionalLong millis) {
        return millis.isEmpty() ? DashboardReadings.UNAVAILABLE
                : String.format(Locale.ROOT, "%.2f s", millis.getAsLong() / 1_000.0);
    }
}
