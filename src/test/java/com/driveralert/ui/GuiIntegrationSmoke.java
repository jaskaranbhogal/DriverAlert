package com.driveralert.ui;

import com.driveralert.DriverAlertApp;
import com.driveralert.controller.DashboardController;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import javax.imageio.ImageIO;
import javafx.application.Platform;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Button;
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
            fx(() -> {
                snapshot(application.stage().getScene(), destination.resolve("live-idle.png"));
                application.stage().setWidth(1200);
                application.stage().setHeight(880);
                application.dashboard().openVideo(clip);
                liveButton(application, "#startButton").fire();
                return null;
            });
            await(() -> ((ImageView) application.navigation().getTabs().getFirst().getContent().lookup("#preview"))
                    .getImage() != null, "rendered recording preview");
            await(() -> !"—".equals(((javafx.scene.control.Label) application.navigation().getTabs().getFirst()
                    .getContent().lookup("#processingFps")).getText()), "updated live readings");
            fx(() -> {
                snapshot(application.stage().getScene(), destination.resolve("live-video-1200.png"));
                navigate(application, "Research & evaluation");
                snapshot(application.stage().getScene(), destination.resolve("research-fixture.png"));
                navigate(application, "Camera settings");
                snapshot(application.stage().getScene(), destination.resolve("camera-settings.png"));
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
                var settings = (ScrollPane) application.navigation().getTabs().get(3).getContent();
                assertPageFits(settings);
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
            System.out.println("GUI smoke passed: compact and 1200 px layouts, sidebar, recording preview, settings, history, timeline, charts, replay and stop.");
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
        page.getScene().getRoot().applyCss();
        page.getScene().getRoot().layout();
        if (page.getContent() instanceof Region content && content.getWidth() > page.getViewportBounds().getWidth() + 2) {
            throw new IllegalStateException("Workspace page exceeds its viewport width.");
        }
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
