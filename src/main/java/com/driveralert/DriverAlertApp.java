package com.driveralert;

import com.driveralert.controller.DashboardController;
import com.driveralert.ui.SessionHistoryView;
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
import javafx.scene.layout.VBox;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.shape.SVGPath;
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
        var navigation = new TabPane(new Tab("Dashboard", liveContent),
                new Tab("Analytics", dashboard.analyticsPage()), new Tab("History", dashboard.historyPage(history)),
                new Tab("Settings", dashboard.settingsPage()));
        navigation.setId("workspacePages");
        navigation.setTabClosingPolicy(TabPane.TabClosingPolicy.UNAVAILABLE);
        navigation.getStyleClass().add("workspace-pages");
        dashboard.connectHistory(history);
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
        var sidebar = new VBox(23, title);
        sidebar.getStyleClass().add("workspace-sidebar");
        var menu = new VBox(4);
        var group = new ToggleGroup();
        for (var page : pages.getTabs()) {
            var link = new ToggleButton(page.getText());
            link.getStyleClass().add("nav-link");
            link.setGraphic(navigationIcon(page.getText()));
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
        sidebar.getChildren().add(menu);
        return sidebar;
    }

    private static Node navigationIcon(String page) {
        var icon = new SVGPath();
        icon.setContent(switch (page) {
            case "Dashboard" -> "M1 1 H15 V15 H1 Z M1 6 H15 M6 6 V15";
            case "Analytics" -> "M1 1 V15 H15 M4 11 L7 8 L10 10 L15 4";
            case "History" -> "M8 1 A7 7 0 1 1 7.99 1 M8 4 V8 L11 10";
            case "Settings" -> "M2 4 H14 M2 8 H14 M2 12 H14 M5 2 V6 M11 6 V10 M7 10 V14";
            default -> throw new IllegalArgumentException("Unknown workspace page " + page);
        });
        icon.getStyleClass().add("nav-icon");
        var cell = new javafx.scene.layout.StackPane(icon);
        cell.setMinSize(18, 18);
        return cell;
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
