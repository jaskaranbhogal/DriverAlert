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
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Slider;
import javafx.scene.control.TabPane;
import javafx.scene.control.TableView;
import javafx.scene.control.ToggleButton;
import javafx.scene.image.ImageView;
import javafx.stage.Stage;

/** Opt-in graphical integration check using a caller-supplied, generated video fixture. */
public final class GuiIntegrationSmoke {
    private record Ui(DriverAlertApp app, Stage stage, TabPane navigation) {}

    private GuiIntegrationSmoke() {}

    public static void main(String[] args) throws Exception {
        Path clip = Path.of(args[0]).toAbsolutePath();
        Path destination = Path.of(args[1]).toAbsolutePath();
        Platform.startup(() -> Platform.setImplicitExit(false));
        Ui ui = null;
        try {
            ui = fx(() -> open(clip));
            Ui application = ui;
            await(() -> application.stage().getScene().getHeight() < 650, "compact window");
            fx(() -> {
                snapshot(application.stage().getScene(), destination.resolve("live-idle.png"));
                liveButton(application, "#startButton").fire();
                return null;
            });
            await(() -> preview(application).getImage() != null, "decoded video frame");
            fx(() -> {
                checkSplitLayout(application);
                application.stage().setWidth(1100);
                application.stage().setHeight(760);
                return null;
            });
            await(() -> application.stage().getScene().getHeight() > 700, "resized window");
            fx(() -> {
                checkSplitLayout(application);
                application.navigation().getSelectionModel().select(1);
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
                details.getSelectionModel().select(2);
                snapshot(application.stage().getScene(), destination.resolve("history-fixture.png"));
                application.navigation().getSelectionModel().select(2);
                application.navigation().getSelectionModel().select(3);
                application.navigation().getSelectionModel().select(0);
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
            System.out.println("GUI smoke passed: split layout, image fit, settings, charts, video EOF, history, replay and source switching.");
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

    private static void checkSplitLayout(Ui ui) {
        var live = ui.navigation().getTabs().getFirst().getContent();
        var camera = live.lookup("#cameraPanel");
        var scroll = (ScrollPane) live.lookup("#telemetryScroll");
        var settings = (ToggleButton) live.lookup("#settingsButton");
        var image = preview(ui);
        var scene = ui.stage().getScene();
        scene.getRoot().layout();
        var cameraBounds = camera.localToScene(camera.getLayoutBounds());
        settings.setSelected(true);
        scene.getRoot().applyCss();
        scene.getRoot().layout();
        scroll.setVvalue(1);
        scene.getRoot().layout();
        var pane = live.lookup("#previewPane");
        var fit = image.getBoundsInParent();
        var available = pane.getLayoutBounds();
        if (!cameraBounds.equals(camera.localToScene(camera.getLayoutBounds()))
                || scroll.getContent().getLayoutBounds().getHeight() <= scroll.getViewportBounds().getHeight()
                || fit.getWidth() <= 0 || fit.getHeight() <= 0
                || fit.getMinX() < -.5 || fit.getMinY() < -.5
                || fit.getMaxX() > available.getWidth() + .5 || fit.getMaxY() > available.getHeight() + .5
                || Math.abs(fit.getWidth() / fit.getHeight() - image.getImage().getWidth() / image.getImage().getHeight()) > .01) {
            throw new IllegalStateException("Settings or telemetry scrolling moved or clipped the preview. Camera before "
                    + cameraBounds + ", camera after " + camera.localToScene(camera.getLayoutBounds())
                    + ", image " + fit + ", preview " + available + ", telemetry height "
                    + scroll.getContent().getLayoutBounds().getHeight() + ", viewport height "
                    + scroll.getViewportBounds().getHeight());
        }
        scroll.setVvalue(0);
        var slider = (Slider) live.lookup("#sensitivity");
        slider.setValue(-25);
        var active = (Label) live.lookup("#activeThresholds");
        if (!active.getText().contains("Close 0.200")
                || !((Label) live.lookup("#settingsState")).getText().contains("Unapplied")) {
            throw new IllegalStateException("Draft sensitivity was not distinguished from active thresholds.");
        }
        liveButton(ui, "#applyDetection").fire();
        if (!active.getText().contains("Close 0.150")) {
            throw new IllegalStateException("Applied sensitivity was not reflected in the active EAR threshold.");
        }
        liveButton(ui, "#resetDetection").fire();
        var chart = (ChoiceBox<?>) live.lookup("#chartSeries");
        if (!chart.getItems().containsAll(List.of("Eye aspect ratio", "Mouth aspect ratio",
                "Rolling eye closure", "Head pose", "Fatigue score"))) {
            throw new IllegalStateException("Monitoring chart options are missing: " + chart.getItems());
        }
        for (int index = 0; index < chart.getItems().size(); index++) {
            chart.getSelectionModel().select(index);
        }
        settings.setSelected(false);
    }

    private static ImageView preview(Ui ui) {
        return (ImageView) ui.navigation().getTabs().getFirst().getContent().lookup("#preview");
    }

    private static Ui open(Path clip) throws Exception {
        var stage = new Stage();
        var app = new DriverAlertApp();
        app.start(stage);
        stage.setWidth(stage.getMinWidth());
        stage.setHeight(stage.getMinHeight());
        var root = (TabPane) stage.getScene().getRoot();
        var controller = DriverAlertApp.class.getDeclaredField("dashboard");
        controller.setAccessible(true);
        var dashboard = (DashboardController) controller.get(app);
        dashboard.openVideo(clip);
        return new Ui(app, stage, root);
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
