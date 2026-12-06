package com.driveralert.ui;

import com.driveralert.model.HeadPoseSettings;
import com.driveralert.service.MonitoringService;
import javafx.event.ActionEvent;
import javafx.geometry.Insets;
import javafx.scene.control.ButtonBar.ButtonData;
import javafx.scene.control.ButtonType;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.VBox;
import javafx.stage.Window;

public final class PoseSettingsDialog {
    private PoseSettingsDialog() {}

    public static void show(Window owner, MonitoringService service) {
        var settings = service.latest().pose().settings();
        var dialog = new Dialog<Void>();
        dialog.initOwner(owner);
        dialog.setTitle("Head pose settings");
        var pane = dialog.getDialogPane();
        pane.getStylesheets().add(PoseSettingsDialog.class.getResource("/css/styles.css").toExternalForm());
        pane.getStyleClass().add("summary-dialog");

        var apply = new ButtonType("Apply", ButtonData.OK_DONE);
        var reset = new ButtonType("Reset pose defaults and neutral", ButtonData.OTHER);
        pane.getButtonTypes().addAll(apply, reset, ButtonType.CANCEL);
        var axes = new CheckBox("Show projected pose axes on the preview");
        axes.setSelected(settings.showAxes());
        var grid = new GridPane(12, 7);
        var turn = field(grid, "Head turn (°)", settings.turnDegrees());
        var pitch = field(grid, "Up or down (°)", settings.pitchDegrees());
        var tilt = field(grid, "Head tilt (°)", settings.tiltDegrees());
        var sustained = field(grid, "Sustained orientation (ms)", settings.sustainedMillis());
        var excursion = field(grid, "Nod excursion (°)", settings.nodDegrees());
        var recovery = field(grid, "Nod recovery (°)", settings.nodRecoveryDegrees());
        var minimum = field(grid, "Minimum nod excursion time (ms)", settings.nodMinimumMillis());
        var maximum = field(grid, "Maximum nod episode (ms)", settings.nodMaximumMillis());
        var smoothing = field(grid, "Smoothing time constant (ms)", settings.smoothingMillis());
        var fit = field(grid, "Maximum fit error (% of eye span)",
                java.math.BigDecimal.valueOf(settings.maximumReprojectionError()).movePointRight(2).stripTrailingZeros());
        var error = new Label();
        error.setWrapText(true);
        error.setMaxWidth(460);
        error.getStyleClass().add("error-message");
        error.setVisible(false);
        error.managedProperty().bind(error.visibleProperty());
        var content = new VBox(10, axes, grid, error);
        content.setPadding(new Insets(12));
        content.getStyleClass().add("preferences");
        pane.setContent(content);

        pane.lookupButton(apply).addEventFilter(ActionEvent.ACTION, event -> {
            try {
                service.configurePose(new HeadPoseSettings(axes.isSelected(), decimal(turn), decimal(pitch), decimal(tilt),
                        integer(sustained), decimal(excursion), decimal(recovery), integer(minimum),
                        integer(maximum), integer(smoothing), decimal(fit) / 100));
            } catch (IllegalArgumentException e) {
                error.setText(e instanceof NumberFormatException
                        ? "Enter numbers for angles and fit error, and whole numbers for milliseconds." : e.getMessage());
                error.setVisible(true);
                event.consume();
            }
        });
        pane.lookupButton(reset).addEventFilter(ActionEvent.ACTION, event -> {
            service.resetPose();
            dialog.close();
        });
        dialog.show();
    }

    private static TextField field(GridPane grid, String name, Number value) {
        var input = new TextField(value.toString());
        input.setPrefColumnCount(6);
        var label = new Label(name);
        label.setLabelFor(input);
        grid.addRow(grid.getRowCount(), label, input);
        return input;
    }

    private static double decimal(TextField field) { return Double.parseDouble(field.getText().trim()); }
    private static long integer(TextField field) { return Long.parseLong(field.getText().trim()); }
}
