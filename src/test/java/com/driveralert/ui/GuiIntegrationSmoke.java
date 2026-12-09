package com.driveralert.ui;

import com.driveralert.DriverAlertApp;
import com.driveralert.controller.DashboardController;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import javax.imageio.ImageIO;
import javafx.application.Platform;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.ChoiceBox;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Label;
import javafx.scene.control.Slider;
import javafx.scene.control.TitledPane;
import javafx.scene.control.TabPane;
import javafx.scene.control.TableView;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ScrollPane;
import javafx.scene.image.ImageView;
import javafx.scene.layout.Region;
import javafx.stage.Window;
import javafx.stage.Stage;

/** Opt-in graphical integration check using a caller-supplied, generated video fixture. */
public final class GuiIntegrationSmoke {
    private record Ui(DriverAlertApp app, Stage stage, TabPane navigation, DashboardController dashboard) {}

    private GuiIntegrationSmoke() {}

    public static void main(String[] args) throws Exception {
        Path clip = Path.of(args[0]).toAbsolutePath();
        Path destination = Path.of(args[1]).toAbsolutePath();
        Platform.startup(() -> Platform.setImplicitExit(false));
        Ui ui = null;
        try {
            ui = fx(GuiIntegrationSmoke::open);
            Ui application = ui;
            await(() -> application.stage().getScene().getHeight() < 650, "compact window");
            fx(() -> {
                if (!application.navigation().getTabs().stream().map(javafx.scene.control.Tab::getText).toList()
                        .equals(List.of("Dashboard", "Analytics", "History", "Settings"))) {
                    throw new IllegalStateException("Primary navigation must have four sections in order.");
                }
                snapshot(application.stage().getScene(), destination.resolve("dashboard-idle.png"));
                navigate(application, "Analytics");
                if (page(application, "Analytics").lookup("#diagnostics").isVisible()) {
                    throw new IllegalStateException("Diagnostics are visible by default.");
                }
                navigate(application, "Settings");
                ((CheckBox) page(application, "Settings").lookup("#diagnosticMode")).fire();
                navigate(application, "Dashboard");
                application.dashboard().openVideo(clip);
                liveButton(application, "#startButton").fire();
                return null;
            });
            await(() -> preview(application).getImage() != null, "rendered recording preview");
            fx(() -> {
                checkDashboard(application);
                application.stage().setWidth(1200);
                application.stage().setHeight(880);
                return null;
            });
            await(() -> application.stage().getScene().getWidth() >= 1190, "1200 px window");
            await(() -> !"—".equals(((Label) live(application).lookup("#sessionDuration")).getText())
                    && !liveButton(application, "#stopButton").isDisabled(), "active session readings");
            fx(() -> {
                checkDashboard(application);
                snapshot(application.stage().getScene(), destination.resolve("dashboard-video-1200.png"));
                navigate(application, "Analytics");
                checkChartSeries(application);
                if (!page(application, "Analytics").lookup("#diagnostics").isVisible()) {
                    throw new IllegalStateException("Diagnostic mode did not reveal the readout.");
                }
                snapshot(application.stage().getScene(), destination.resolve("analytics.png"));
                navigate(application, "Settings");
                snapshot(application.stage().getScene(), destination.resolve("settings.png"));
                checkSettings(application);
                navigate(application, "History");
                return null;
            });
            await(() -> !historyButton(application, "Save latest session").isDisabled(), "video EOF and completed session");
            fx(() -> {
                historyButton(application, "Save latest session").fire();
                return null;
            });
            await(() -> historyTable(application).getItems().size() == 1, "saved history row");
            fx(() -> {
                historyTable(application).getSelectionModel().selectFirst();
                var history = page(application, "History");
                var details = (TabPane) history.lookup(".history-details .tab-pane");
                if (details == null || details.getTabs().size() != 4) {
                    throw new IllegalStateException("History detail tabs unavailable.");
                }
                details.getSelectionModel().select(1);
                if (!details.getTabs().get(1).getContent().isVisible()) {
                    throw new IllegalStateException("Timeline did not become visible.");
                }
                snapshot(application.stage().getScene(), destination.resolve("history-fixture.png"));
                details.getSelectionModel().select(2);
                application.stage().setWidth(application.stage().getMinWidth());
                application.stage().setHeight(application.stage().getMinHeight());
                return null;
            });
            await(() -> application.stage().getScene().getWidth() <= 880, "compact workspace resize");
            fx(() -> {
                assertPageFits((ScrollPane) page(application, "History"));
                navigate(application, "Settings");
                var settings = application.navigation().getTabs().get(3).getContent();
                checkPinnedSettings(settings);
                ((Button) settings.lookup("#visionSettingsButton")).fire();
                var visionDialog = Window.getWindows().stream().filter(Window::isShowing)
                        .filter(window -> window instanceof Stage stage
                                && "Vision and distraction settings".equals(stage.getTitle()))
                        .findFirst().orElseThrow(() -> new IllegalStateException("Vision settings did not open."));
                visionDialog.hide();
                navigate(application, "Dashboard");
                if (liveButton(application, "#startButton").isDisabled()) {
                    throw new IllegalStateException("Replay unavailable after navigation.");
                }
                liveButton(application, "#startButton").fire();
                return null;
            });
            await(() -> preview(application).getImage() != null, "replay preview after EOF");
            fx(() -> {
                liveButton(application, "#stopButton").fire();
                return null;
            });
            await(() -> !liveButton(application, "#startButton").isDisabled() && preview(application).getImage() == null,
                    "video stopped and controls restored");
            fx(() -> {
                application.dashboard().openVideo(destination.resolve("missing-fixture.mp4"));
                liveButton(application, "#startButton").fire();
                return null;
            });
            await(() -> "Video unavailable".equals(((Label) live(application).lookup("#detectionStatus")).getText()),
                    "unavailable status for a missing source");
            fx(() -> {
                liveButton(application, "#webcamButton").fire();
                if (!"Start Monitoring".equals(liveButton(application, "#startButton").getAccessibleText())) {
                    throw new IllegalStateException("Webcam controls did not return after recorded playback.");
                }
                return null;
            });
            System.out.println("GUI smoke passed: four sections, dashboard layout at both sizes, calibration controls, "
                    + "diagnostics, settings, analytics, history, replay, stop and source switching.");
        } finally {
            if (ui != null) {
                Ui application = ui;
                fx(() -> {
                    application.app().stop();
                    application.stage().close();
                    return null;
                });
            }
            Platform.exit();
        }
    }

    private static void checkDashboard(Ui ui) {
        var dashboard = live(ui);
        layout(ui.stage().getScene());
        var previewFrame = dashboard.lookup("#previewPane");
        var fit = preview(ui).getBoundsInParent();
        var available = previewFrame.getLayoutBounds();
        var image = preview(ui).getImage();
        if (!dashboard.lookupAll(".scroll-pane").isEmpty()
                || dashboard.lookup("#chartSeries") != null
                || dashboard.lookup("#diagnostics") != null) {
            throw new IllegalStateException("Advanced controls or scrolling remain on Dashboard.");
        }
        for (var id : List.of("#liveEyes", "#liveMouth", "#liveHead", "#potentialYawns", "#inattentionEvents",
                "#sessionDuration", "#startButton", "#stopButton", "#webcamButton", "#videoButton",
                "#calibrateButton", "#calibrationStatus")) {
            var node = dashboard.lookup(id);
            var bounds = node.localToScene(node.getLayoutBounds());
            if (!node.isVisible() || bounds.getMaxX() > ui.stage().getScene().getWidth()
                    || bounds.getMaxY() > ui.stage().getScene().getHeight()) {
                throw new IllegalStateException("Dashboard control is clipped: " + id);
            }
        }
        if (!liveButton(ui, "#calibrateButton").isDisabled()
                || !"Webcam calibration only".equals(((Label) dashboard.lookup("#calibrationStatus")).getText())) {
            throw new IllegalStateException("Recorded playback must show calibration as webcam-only.");
        }
        if (available.getHeight() < 240 || available.getWidth() < 370
                || fit.getWidth() <= 0 || fit.getHeight() <= 0
                || fit.getMinX() < -.5 || fit.getMinY() < -.5
                || fit.getMaxX() > available.getWidth() + .5 || fit.getMaxY() > available.getHeight() + .5
                || Math.abs(fit.getWidth() / fit.getHeight() - image.getWidth() / image.getHeight()) > .01) {
            throw new IllegalStateException("Camera preview is clipped, distorted, or too small. Image " + fit
                    + ", preview " + available);
        }
    }

    private static void checkChartSeries(Ui ui) {
        var chart = (ChoiceBox<?>) page(ui, "Analytics").lookup("#chartSeries");
        if (!chart.getItems().containsAll(List.of("Eye aspect ratio", "Mouth aspect ratio",
                "Rolling eye closure", "Head pose", "Fatigue score", "Distraction score", "Phone confidence"))) {
            throw new IllegalStateException("Monitoring chart options are missing: " + chart.getItems());
        }
        for (int index = 0; index < chart.getItems().size(); index++) {
            chart.getSelectionModel().select(index);
        }
        chart.getSelectionModel().selectFirst();
    }

    private static void checkPinnedSettings(Node settings) {
        var scroll = (ScrollPane) settings.lookup("#cameraSettingsScroll");
        var preview = settings.lookup("#settingsSourcePreview");
        assertPageFits(scroll);
        var position = preview.localToScene(preview.getLayoutBounds());
        scroll.setVvalue(1);
        layout(settings.getScene());
        if (settings.getScene().getHeight() < 650
                && scroll.getContent().getLayoutBounds().getHeight() <= scroll.getViewportBounds().getHeight()) {
            throw new IllegalStateException("Compact settings did not exercise scrolling.");
        }
        if (!position.equals(preview.localToScene(preview.getLayoutBounds()))) {
            throw new IllegalStateException("Scrolling camera settings moved the source preview.");
        }
        scroll.setVvalue(0);
    }

    private static void checkSettings(Ui ui) {
        var settings = ui.navigation().getSelectionModel().getSelectedItem().getContent();
        checkPinnedSettings(settings);
        var buttons = settings.lookupAll(".button").stream().filter(Button.class::isInstance).map(Button.class::cast).toList();
        for (var control : List.of("Calibrate Eyes (EAR)", "Calibrate Mouth (MAR)",
                "Calibrate Neutral head pose", "Calibrate Forward gaze")) {
            if (buttons.stream().noneMatch(button -> control.equals(button.getAccessibleText()) && button.isDisabled())) {
                throw new IllegalStateException("Expected a webcam-only control in Settings: " + control);
            }
        }
        if (buttons.stream().noneMatch(button -> "Reset all calibrations".equals(button.getText()))) {
            throw new IllegalStateException("Global calibration reset is missing from Settings.");
        }
        var advanced = settings.lookupAll(".titled-pane").stream().filter(node -> node instanceof TitledPane pane
                && "Advanced detection".equals(pane.getText())).map(TitledPane.class::cast).findFirst().orElseThrow();
        advanced.setAnimated(false);
        advanced.setExpanded(true);
        layout(settings.getScene());
        var slider = (Slider) settings.lookup("#sensitivity");
        var state = (Label) settings.lookup("#settingsState");
        var active = (Label) settings.lookup("#activeThresholds");
        slider.setValue(-25);
        if (!active.getText().contains("Close 0.200") || !state.getText().contains("Unapplied")) {
            throw new IllegalStateException("Draft sensitivity changed the active EAR threshold or missed the draft indicator.");
        }
        ((Button) settings.lookup("#applyDetection")).fire();
        if (!active.getText().contains("Close 0.150") || !state.getText().contains("are applied")) {
            throw new IllegalStateException("Apply did not update the active EAR threshold and applied indicator.");
        }
        ((Button) settings.lookup("#resetDetection")).fire();
        if (!active.getText().contains("Close 0.200") || slider.getValue() != 0 || !state.getText().contains("are applied")) {
            throw new IllegalStateException("Reset did not restore the active and edited defaults.");
        }
    }

    private static Node page(Ui ui, String name) {
        return ui.navigation().getTabs().stream().filter(tab -> name.equals(tab.getText())).findFirst().orElseThrow().getContent();
    }

    private static Node live(Ui ui) {
        return page(ui, "Dashboard");
    }

    private static ImageView preview(Ui ui) {
        return (ImageView) live(ui).lookup("#preview");
    }

    private static Ui open() throws Exception {
        var stage = new Stage();
        var app = new DriverAlertApp();
        app.start(stage);
        stage.setWidth(stage.getMinWidth());
        stage.setHeight(stage.getMinHeight());
        var root = (TabPane) stage.getScene().lookup("#workspacePages");
        var controller = DriverAlertApp.class.getDeclaredField("dashboard");
        controller.setAccessible(true);
        var dashboard = (DashboardController) controller.get(app);
        return new Ui(app, stage, root, dashboard);
    }

    private static void navigate(Ui ui, String page) {
        var link = ui.stage().getScene().getRoot().lookupAll(".nav-link").stream()
                .filter(node -> node instanceof ToggleButton button && page.equals(button.getText()))
                .map(ToggleButton.class::cast).findFirst().orElseThrow();
        link.fire();
        if (!link.isSelected() || !page.equals(ui.navigation().getSelectionModel().getSelectedItem().getText())) {
            throw new IllegalStateException("Sidebar did not switch to " + page);
        }
    }

    private static void assertPageFits(ScrollPane page) {
        layout(page.getScene());
        if (page.getContent() instanceof Region content && content.getWidth() > page.getViewportBounds().getWidth() + 2) {
            throw new IllegalStateException("Workspace page exceeds its viewport width.");
        }
    }

    private static void layout(Scene scene) {
        scene.getRoot().applyCss();
        scene.getRoot().layout();
    }

    private static Button liveButton(Ui ui, String id) {
        return (Button) ui.navigation().getTabs().getFirst().getContent().lookup(id);
    }

    private static Button historyButton(Ui ui, String label) {
        return page(ui, "History").lookupAll(".button").stream()
                .filter(node -> node instanceof Button button && label.equals(button.getText())).map(Button.class::cast)
                .findFirst().orElseThrow();
    }

    private static TableView<?> historyTable(Ui ui) {
        Node content = page(ui, "History");
        return content.lookupAll(".table-view").stream().filter(node -> "Saved sessions. Select multiple rows to compare."
                .equals(node.getAccessibleText())).map(TableView.class::cast).findFirst().orElseThrow();
    }

    private static void await(java.util.concurrent.Callable<Boolean> test, String description) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(20);
        do {
            if (fx(test)) {
                return;
            }
            Thread.sleep(80);
        } while (System.nanoTime() < deadline);
        throw new IllegalStateException("Timed out waiting for " + description);
    }

    private static <T> T fx(java.util.concurrent.Callable<T> operation) throws Exception {
        var result = new CompletableFuture<T>();
        Platform.runLater(() -> {
            try {
                result.complete(operation.call());
            } catch (Exception e) {
                result.completeExceptionally(e);
            }
        });
        return result.get(12, TimeUnit.SECONDS);
    }

    private static void snapshot(Scene scene, Path path) throws java.io.IOException {
        Files.createDirectories(path.getParent());
        var image = scene.snapshot(null);
        var output = new BufferedImage((int) image.getWidth(), (int) image.getHeight(), BufferedImage.TYPE_INT_RGB);
        var reader = image.getPixelReader();
        for (int y = 0; y < output.getHeight(); y++) {
            for (int x = 0; x < output.getWidth(); x++) {
                output.setRGB(x, y, reader.getArgb(x, y));
            }
        }
        ImageIO.write(output, "png", path.toFile());
    }
}
