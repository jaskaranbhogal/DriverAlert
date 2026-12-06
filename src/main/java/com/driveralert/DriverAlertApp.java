package com.driveralert;

import com.driveralert.controller.DashboardController;
import com.driveralert.ui.SessionHistoryView;
import java.io.IOException;
import javafx.application.Application;
import javafx.fxml.FXMLLoader;
import javafx.scene.Scene;
import javafx.scene.Node;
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
        var navigation = new TabPane(live, new Tab("Session history", history));
        navigation.setTabClosingPolicy(TabPane.TabClosingPolicy.UNAVAILABLE);
        navigation.getStyleClass().add("workspace");
        dashboard.connectHistory(history, () -> navigation.getSelectionModel().getSelectedItem() == live);
        var scene = new Scene(navigation, 1100, 670);
        scene.getStylesheets().add(getClass().getResource("/css/styles.css").toExternalForm());
        stage.setTitle("DriverAlert");
        stage.setMinWidth(850);
        stage.setMinHeight(620);
        stage.setScene(scene);
        stage.show();
    }

    @Override
    public void stop() {
        if (dashboard != null) {
            dashboard.close();
        }
        if (history != null) {
            history.close();
        }
    }
}
