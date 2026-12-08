package com.driveralert.ui;

import com.driveralert.model.DistractionSettings;
import com.driveralert.model.VisionSettings;
import com.driveralert.model.VisionSettings.Provider;
import com.driveralert.service.MonitoringService;
import javafx.event.ActionEvent;
import javafx.geometry.Insets;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.VBox;
import javafx.stage.Window;

public final class VisionSettingsDialog {
    private VisionSettingsDialog() {}

    public static void show(Window owner, MonitoringService service) {
        var vision = service.visionSettings();
        var distraction = service.distractionSettings();
        var dialog = new Dialog<Void>();
        dialog.initOwner(owner);
        dialog.setTitle("Vision and distraction settings");
        var pane = dialog.getDialogPane();
        pane.getStylesheets().add(VisionSettingsDialog.class.getResource("/css/styles.css").toExternalForm());
        pane.getStyleClass().add("session-summary");
        var provider = new ChoiceBox<Provider>();
        provider.getItems().setAll(Provider.values());
        provider.setValue(vision.provider());
        provider.setAccessibleText("Facial vision provider");

        var visionGrid = grid();
        visionGrid.getChildren().addAll(new Label("Face provider"), provider);
        GridPane.setColumnIndex(provider, 1);
        GridPane.setRowIndex(provider, 0);
        var confidence = field(visionGrid, "Phone confidence (0–1)", vision.phoneConfidence());
        var interval = field(visionGrid, "Phone sample interval (ms)", vision.phoneIntervalMillis());
        var lighting = check("Lift shadows before modern inference", vision.lighting());
        var dense = check("Dense facial landmark overlay", vision.denseOverlay());
        var iris = check("Iris overlay", vision.irisOverlay());
        var debug = check("Facial tracking diagnostics", vision.trackingDebug());
        var phones = check("Run phone detector", vision.detectPhones());
        var boxes = check("Phone bounding boxes", vision.phoneOverlay());
        var status = service.latest().vision();
        var availability = new Label("Modern models " + (status.modernInstalled() ? "installed" : "missing")
                + " · Phone model " + (status.phoneInstalled() ? "installed" : "missing"));
        var options = new VBox(8, availability, visionGrid, lighting, dense, iris, debug, phones, boxes);

        var gazeGrid = grid();
        var h = field(gazeGrid, "Horizontal gaze threshold", distraction.horizontalThreshold());
        var v = field(gazeGrid, "Vertical gaze threshold", distraction.verticalThreshold());
        var gaze = field(gazeGrid, "Sustained gaze (ms)", distraction.gazeMillis());
        var down = field(gazeGrid, "Sustained down gaze (ms)", distraction.downMillis());
        var head = field(gazeGrid, "Sustained orientation (ms)", distraction.orientationMillis());
        var phone = field(gazeGrid, "Sustained phone presence (ms)", distraction.phoneMillis());
        var gw = field(gazeGrid, "Gaze weight", distraction.gazeWeight());
        var hw = field(gazeGrid, "Orientation weight", distraction.orientationWeight());
        var pw = field(gazeGrid, "Phone-related weight", distraction.phoneWeight());
        var score = field(gazeGrid, "Warning score (0–100)", distraction.warningThreshold());
        var duration = field(gazeGrid, "Warning confirmation (ms)", distraction.warningMillis());
        var audio = check("Enable distraction audio", distraction.audio());

        var visionTab = new Tab("Vision", scroll(options));
        var distractionTab = new Tab("Distraction", scroll(new VBox(8, gazeGrid, audio)));
        var tabs = new TabPane(visionTab, distractionTab);
        tabs.setTabClosingPolicy(TabPane.TabClosingPolicy.UNAVAILABLE);
        tabs.getStyleClass().add("advanced-vision-settings");
        var error = new Label();
        error.setWrapText(true);
        error.setMaxWidth(410);
        error.getStyleClass().add("error-message");
        error.setVisible(false);
        error.managedProperty().bind(error.visibleProperty());
        var content = new VBox(8, tabs, error);
        pane.setContent(content);
        pane.getButtonTypes().addAll(ButtonType.APPLY, ButtonType.CANCEL);
        pane.lookupButton(ButtonType.APPLY).addEventFilter(ActionEvent.ACTION, event -> {
            try {
                var next = new VisionSettings(provider.getValue(), lighting.isSelected(), dense.isSelected(),
                        iris.isSelected(), phones.isSelected(), boxes.isSelected(), decimal(confidence), integer(interval), debug.isSelected());
                var attention = new DistractionSettings(decimal(h), decimal(v), integer(gaze), integer(down),
                        integer(head), integer(phone), Math.toIntExact(integer(gw)), Math.toIntExact(integer(hw)),
                        Math.toIntExact(integer(pw)), decimal(score), integer(duration), audio.isSelected());
                if (!service.configureVision(next, attention)) throw new IllegalArgumentException("Stop monitoring before applying settings.");
                dialog.close();
            } catch (IllegalArgumentException | ArithmeticException e) {
                error.setText(e instanceof NumberFormatException ? "Enter valid numbers in each field." : e.getMessage());
                error.setVisible(true);
                event.consume();
            }
        });
        dialog.show();
    }

    private static GridPane grid() { return new GridPane(12, 7); }

    private static ScrollPane scroll(Node body) {
        var wrapper = new VBox(body);
        wrapper.setPadding(new Insets(12));
        wrapper.getStyleClass().addAll("preferences", "summary-content");
        var scroll = new ScrollPane(wrapper);
        scroll.setFitToWidth(true);
        scroll.setPrefViewportHeight(340);
        scroll.setPrefViewportWidth(380);
        scroll.getStyleClass().add("summary-scroll");
        return scroll;
    }

    private static TextField field(GridPane grid, String name, Object value) {
        var label = new Label(name);
        var input = new TextField(value.toString());
        input.setPrefColumnCount(6);
        label.setLabelFor(input);
        grid.addRow(grid.getRowCount(), label, input);
        return input;
    }

    private static CheckBox check(String title, boolean selected) {
        var box = new CheckBox(title);
        box.setSelected(selected);
        return box;
    }

    private static double decimal(TextField field) { return Double.parseDouble(field.getText().trim()); }
    private static long integer(TextField field) { return Long.parseLong(field.getText().trim()); }
}
