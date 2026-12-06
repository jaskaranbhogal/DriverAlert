package com.driveralert.ui;

import com.driveralert.model.AssessmentSettings;
import com.driveralert.model.AssessmentSettings.Weights;
import com.driveralert.service.MonitoringService;
import java.math.BigDecimal;
import javafx.event.ActionEvent;
import javafx.geometry.Insets;
import javafx.scene.control.ButtonBar.ButtonData;
import javafx.scene.control.ButtonType;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TextField;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.VBox;
import javafx.stage.Window;

public final class AssessmentSettingsDialog {
    private AssessmentSettingsDialog() {}

    public static void show(Window owner, MonitoringService service) {
        var settings = service.latest().assessment().settings();
        var dialog = new Dialog<Void>();
        dialog.initOwner(owner);
        dialog.setTitle("Combined assessment settings");
        var pane = dialog.getDialogPane();
        pane.getStylesheets().add(AssessmentSettingsDialog.class.getResource("/css/styles.css").toExternalForm());
        pane.getStyleClass().add("session-summary");

        var apply = new ButtonType("Apply", ButtonData.OK_DONE);
        var reset = new ButtonType("Reset defaults", ButtonData.OTHER);
        pane.getButtonTypes().addAll(apply, reset, ButtonType.CANCEL);
        var grid = new GridPane(10, 7);
        var weights = settings.weights();
        var closure = field(grid, 0, 0, "Sustained closure points", weights.sustained());
        var rolling = field(grid, 1, 0, "Rolling closure points", weights.rolling());
        var yawns = field(grid, 2, 0, "Potential yawn points", weights.yawns());
        var blinks = field(grid, 3, 0, "Blink behavior points", weights.blinks());
        var nods = field(grid, 4, 0, "Potential nod points", weights.nods());
        var window = field(grid, 5, 0, "Evidence window (ms)", settings.windowMillis());
        var valid = field(grid, 6, 0, "Minimum valid time (ms)", settings.minimumValidMillis());
        var coverage = field(grid, 7, 0, "Minimum coverage (%)",
                BigDecimal.valueOf(settings.minimumCoverage()).movePointRight(2).stripTrailingZeros().toPlainString());
        var elevated = field(grid, 0, 2, "Elevated threshold", settings.elevatedThreshold());
        var high = field(grid, 1, 2, "High threshold", settings.highThreshold());
        var critical = field(grid, 2, 2, "Critical threshold", settings.criticalThreshold());
        var margin = field(grid, 3, 2, "Recovery margin", settings.recoveryMargin());
        var escalation = field(grid, 4, 2, "Escalation delay (ms)", settings.escalationMillis());
        var recovery = field(grid, 5, 2, "Recovery delay (ms)", settings.recoveryMillis());
        var cooldown = field(grid, 6, 2, "Notification cooldown (ms)", settings.notificationCooldownMillis());
        var notifyHigh = new CheckBox("Notify at High as well as Critical");
        notifyHigh.setSelected(settings.notifyHigh());
        var audio = new CheckBox("Enable combined-assessment audio");
        audio.setSelected(settings.combinedAudio());
        var error = new Label();
        error.setWrapText(true);
        error.setMaxWidth(510);
        error.getStyleClass().add("error-message");
        error.setVisible(false);
        error.managedProperty().bind(error.visibleProperty());
        var content = new VBox(11, grid, notifyHigh, audio, error);
        content.setPadding(new Insets(14));
        content.getStyleClass().addAll("preferences", "summary-content");
        var scroll = new ScrollPane(content);
        scroll.getStyleClass().add("summary-scroll");
        scroll.setFitToWidth(true);
        scroll.setPrefViewportHeight(385);
        pane.setContent(scroll);

        pane.lookupButton(apply).addEventFilter(ActionEvent.ACTION, event -> {
            try {
                service.configureAssessment(new AssessmentSettings(new Weights(number(closure), number(rolling),
                        number(yawns), number(blinks), number(nods)), millis(window), millis(valid),
                        number(coverage) / 100, number(elevated), number(high), number(critical), number(margin),
                        millis(escalation), millis(recovery), millis(cooldown), notifyHigh.isSelected(), audio.isSelected()));
            } catch (IllegalArgumentException e) {
                error.setText(e instanceof NumberFormatException
                        ? "Use numbers for weights, coverage and thresholds, and whole milliseconds for time." : e.getMessage());
                error.setVisible(true);
                scroll.setVvalue(1);
                event.consume();
            }
        });
        pane.lookupButton(reset).addEventFilter(ActionEvent.ACTION, event -> {
            service.configureAssessment(AssessmentSettings.defaults());
            dialog.close();
        });
        dialog.show();
    }

    private static TextField field(GridPane grid, int row, int column, String name, Object value) {
        var input = new TextField(value.toString());
        input.setPrefColumnCount(6);
        var label = new Label(name);
        label.setLabelFor(input);
        grid.add(label, column, row);
        grid.add(input, column + 1, row);
        return input;
    }

    private static double number(TextField field) { return Double.parseDouble(field.getText().trim()); }
    private static long millis(TextField field) { return Long.parseLong(field.getText().trim()); }
}
