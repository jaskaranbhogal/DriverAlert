package com.driveralert;

import com.driveralert.controller.DashboardController;
import java.io.IOException;
import javafx.application.Application;
import javafx.fxml.FXMLLoader;
import javafx.scene.Scene;
import javafx.stage.Stage;

public final class DriverAlertApp extends Application {
    private DashboardController dashboard;

    @Override
    public void start(Stage stage) throws IOException {
        var loader = new FXMLLoader(getClass().getResource("/fxml/dashboard.fxml"));
        var scene = new Scene(loader.load(), 1100, 670);
        dashboard = loader.getController();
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
    }
}
