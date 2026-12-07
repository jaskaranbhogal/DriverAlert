package com.driveralert;

import com.driveralert.controller.DashboardController;
import com.driveralert.ui.SessionHistoryView;
import com.driveralert.ui.ProductInfoView;
import java.io.IOException;
import java.util.concurrent.TimeUnit;
import javafx.application.Application;
import javafx.fxml.FXMLLoader;
import javafx.scene.Scene;
import javafx.scene.Node;
import javafx.geometry.Pos;
import javafx.scene.control.Label;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.stage.Stage;

public final class DriverAlertApp extends Application {
    private DashboardController dashboard;
    private SessionHistoryView history;

    @Override
    public void start(Stage stage) throws IOException {
        var loader = new FXMLLoader(getClass().getResource("/fxml/dashboard.fxml"));
        Node liveContent = loader.load();
        dashboard = loader.getController();
        history = new SessionHistoryView();
        var live = new Tab("Live monitoring", liveContent);
        var navigation = new TabPane(live, new Tab("Session history", com.driveralert.ui.WorkspaceCards.page(history)),
                new Tab("Research & evaluation", dashboard.researchPage()),
                new Tab("Camera settings", dashboard.cameraSettingsPage()), new Tab("About", ProductInfoView.about()));
        navigation.setId("workspacePages");
        navigation.setTabClosingPolicy(TabPane.TabClosingPolicy.UNAVAILABLE);
        navigation.getStyleClass().add("workspace-pages");
        dashboard.connectHistory(history, () -> navigation.getSelectionModel().getSelectedItem() == live);
        var shell = new BorderPane(navigation);
        shell.getStyleClass().add("workspace");
        shell.setLeft(sidebar(navigation));
        var scene = new Scene(shell, 1200, 850);
        scene.getStylesheets().add(getClass().getResource("/css/styles.css").toExternalForm());
        stage.setTitle("DriverAlert");
        stage.setMinWidth(850);
        stage.setMinHeight(620);
        stage.setScene(scene);
        stage.show();
        if (getParameters() != null) {
            String initialVideo = getParameters().getNamed().get("video");
            if (initialVideo != null && !initialVideo.isBlank()) {
                dashboard.openVideo(java.nio.file.Path.of(initialVideo));
            }
        }
    }

    private static VBox sidebar(TabPane pages) {
        var brand = new Label("DriverAlert");
        brand.getStyleClass().add("workspace-brand");
        var icon = new javafx.scene.shape.Polyline(0, 9, 5, 9, 8, 2, 11, 16, 15, 9, 22, 9);
        icon.getStyleClass().add("brand-wave");
        var mark = new javafx.scene.layout.StackPane(icon);
        mark.getStyleClass().add("brand-mark");
        var title = new HBox(8, mark, brand);
        title.setAlignment(Pos.CENTER_LEFT);
        var sidebar = new VBox(11, title);
        sidebar.getStyleClass().add("workspace-sidebar");
        var menu = new VBox(4);
        var group = new ToggleGroup();
        var icons = java.util.List.of("∿", "◷", "⌁", "⚙", "ⓘ");
        for (var page : pages.getTabs()) {
            var link = new ToggleButton(page.getText());
            link.getStyleClass().add("nav-link");
            var iconLabel = new Label(icons.get(menu.getChildren().size()));
            iconLabel.getStyleClass().add("nav-icon");
            link.setGraphic(iconLabel);
            link.setMaxWidth(Double.MAX_VALUE);
            link.setToggleGroup(group);
            link.setSelected(page == pages.getSelectionModel().getSelectedItem());
            link.setOnAction(event -> {
                pages.getSelectionModel().select(page);
                link.setSelected(true);
            });
            pages.getSelectionModel().selectedItemProperty().addListener(
                    (observable, previous, selected) -> link.setSelected(page == selected));
            menu.getChildren().add(link);
        }
        var spacer = new Region();
        VBox.setVgrow(spacer, Priority.ALWAYS);
        var platform = new Label("JavaFX / OpenCV");
        platform.getStyleClass().add("sidebar-footer");
        sidebar.getChildren().addAll(menu, spacer, platform);
        return sidebar;
    }

    @Override
    public void stop() {
        if (dashboard != null) {
            dashboard.close();
            if (history != null) {
                dashboard.whenMonitoringIdle().completeOnTimeout(null, 4, TimeUnit.SECONDS)
                        .whenComplete((ignored, error) -> history.close());
            }
        } else if (history != null) {
            history.close();
        }
    }
}
