package com.driveralert.ui;

import com.driveralert.util.AppVersion;
import javafx.scene.control.TitledPane;
import javafx.scene.layout.VBox;

import static com.driveralert.ui.WorkspaceCards.*;

public final class ProductInfoView {
    private ProductInfoView() {}

    public static TitledPane about() {
        var info = new VBox(8, text("DriverAlert " + AppVersion.current() + " · Jaskaran Bhogal and Dev Mondal", "muted"),
                text("JavaFX · JavaCV / OpenCV · ONNX Runtime. Model inference and video processing run locally.", "muted"),
                text("Use DriverAlert while seated and stationary. Low light, occlusion and face orientation can "
                        + "interrupt tracking. Observed indicators cannot establish driving fitness.", "muted"));
        var about = new TitledPane("About DriverAlert", info);
        about.setExpanded(false);
        return about;
    }
}
