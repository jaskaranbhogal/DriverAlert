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
                snapshot(application.stage().getScene(), destination.resolve("live-idle.png"));
                application.dashboard().openVideo(clip);
                liveButton(application, "#startButton").fire();
                return null;
            });
            await(() -> preview(application).getImage() != null, "rendered recording preview");
            fx(() -> {
                checkPinnedCamera(application);
                application.stage().setWidth(1200);
                application.stage().setHeight(880);
                return null;
            });
            await(() -> application.stage().getScene().getWidth() >= 1190, "1200 px window");
            await(() -> !"—".equals(((Label) live(application).lookup("#processingFps")).getText()), "updated live readings");
            fx(() -> {
                checkPinnedCamera(application);
                checkChartSeries(application);
                snapshot(application.stage().getScene(), destination.resolve("live-video-1200.png"));
                navigate(application, "Research & evaluation");
                snapshot(application.stage().getScene(), destination.resolve("research-fixture.png"));
                navigate(application, "Camera settings");
                snapshot(application.stage().getScene(), destination.resolve("camera-settings.png"));
                checkSettings(application);
                navigate(application, "Session history");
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
                var history = application.navigation().getTabs().get(1).getContent();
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
                assertPageFits((ScrollPane) application.navigation().getTabs().get(1).getContent());
                navigate(application, "Camera settings");
                var settings = application.navigation().getTabs().get(3).getContent();
                checkPinnedSettings(settings);
                ((Button) settings.lookup("#visionSettingsButton")).fire();
                var visionDialog = Window.getWindows().stream().filter(Window::isShowing)
                        .filter(window -> window instanceof Stage stage
                                && "Vision and distraction settings".equals(stage.getTitle()))
                        .findFirst().orElseThrow(() -> new IllegalStateException("Vision settings did not open."));
                visionDialog.hide();
                navigate(application, "About");
                snapshot(application.stage().getScene(), destination.resolve("about.png"));
                navigate(application, "Live monitoring");
                if (liveButton(application, "#startButton").isDisabled()) {
                    throw new IllegalStateException("Replay unavailable after navigation.");
                }
                liveButton(application, "#startButton").fire();
                liveButton(application, "#stopButton").fire();
                return null;
            });
            await(() -> !liveButton(application, "#startButton").isDisabled(), "video stopped and controls restored");
            fx(() -> {
                liveButton(application, "#webcamButton").fire();
                if (!"Start Monitoring".equals(liveButton(application, "#startButton").getAccessibleText())) {
                    throw new IllegalStateException("Webcam controls did not return after recorded playback.");
                }
                return null;
            });
            System.out.println("GUI smoke passed: pinned previews at both sizes, sidebar, settings apply/reset, all chart series, history, replay, stop and source switching.");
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

    private static void checkPinnedCamera(Ui ui) {
        var live = live(ui);
        var camera = live.lookup("#cameraPanel");
        var scroll = (ScrollPane) live.lookup("#telemetryScroll");
        var details = (TitledPane) live.lookup("#distractionPanel");
        details.setAnimated(false);
        details.setExpanded(true);
        layout(ui.stage().getScene());
        var position = camera.localToScene(camera.getLayoutBounds());
        scroll.setVvalue(1);
        layout(ui.stage().getScene());
        var fit = preview(ui).getBoundsInParent();
        var available = live.lookup("#previewPane").getLayoutBounds();
        var image = preview(ui).getImage();
        if (!position.equals(camera.localToScene(camera.getLayoutBounds()))
                || scroll.getContent().getLayoutBounds().getHeight() <= scroll.getViewportBounds().getHeight()
                || fit.getWidth() <= 0 || fit.getHeight() <= 0
                || fit.getMinX() < -.5 || fit.getMinY() < -.5
                || fit.getMaxX() > available.getWidth() + .5 || fit.getMaxY() > available.getHeight() + .5
                || Math.abs(fit.getWidth() / fit.getHeight() - image.getWidth() / image.getHeight()) > .01) {
            throw new IllegalStateException("Telemetry scrolling moved or clipped the camera. Camera before "
                    + position + ", after " + camera.localToScene(camera.getLayoutBounds())
                    + ", image " + fit + ", preview " + available
                    + ", telemetry viewport " + scroll.getViewportBounds());
        }
        scroll.setVvalue(0);
        details.setExpanded(false);
        details.setAnimated(true);
    }

    private static void checkChartSeries(Ui ui) {
        var chart = (ChoiceBox<?>) live(ui).lookup("#chartSeries");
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
        var slider = (Slider) settings.lookup("#sensitivity");
        var state = (Label) settings.lookup("#settingsState");
        var active = (Label) live(ui).lookup("#activeThresholds");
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

    private static Node live(Ui ui) {
        return ui.navigation().getTabs().getFirst().getContent();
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
        return ui.navigation().getTabs().get(1).getContent().lookupAll(".button").stream()
                .filter(node -> node instanceof Button button && label.equals(button.getText())).map(Button.class::cast)
                .findFirst().orElseThrow();
    }

    private static TableView<?> historyTable(Ui ui) {
        Node content = ui.navigation().getTabs().get(1).getContent();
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
