package com.driveralert.ui;

import com.driveralert.util.AppVersion;
import javafx.geometry.Insets;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.layout.VBox;

public final class ProductInfoView {
    private ProductInfoView() {}

    public static ScrollPane research() {
        return page("Research and evaluation",
                section("Understanding the live signals",
                        "EAR measures relative eye openness. MAR measures inner-mouth opening. "
                                + "Rolling eye closure estimates the share of valid eye-tracking time classified as closed."),
                section("Head pose",
                        "Pitch, yaw and roll estimate face orientation relative to the active neutral baseline. "
                                + "Sustained orientation and potential nods describe observed movements."),
                section("Experimental fatigue score",
                        "The score combines observed eye, mouth and pose indicators on a 0–100 scale. "
                                + "Missing evidence can leave a partial range. The direct EAR warning remains independent."),
                section("Reproduce the experiments",
                        "The evaluation runner compares timestamped events with the same detector logic used here. "
                                + "Use docs/evaluation.md in the project checkout for commands, annotation templates and methods. "
                                + "Session history can export complete local session data."),
                section("Validation scope",
                        "Synthetic observations exercise detector timing. Scripted recordings can assess behavior recognition. "
                                + "Physiological fatigue and automotive safety are outside the project’s validation scope."));
    }

    public static ScrollPane about() {
        return page("DriverAlert", section("Version " + AppVersion.current(),
                        "Jaskaran Bhogal and Dev Mondal · CSC311 Advanced Programming"),
                section("Get started",
                        "Choose Webcam and Start, or open a local recording and choose Play video. "
                                + "For live calibration, face the camera in even light and keep your eyes naturally open. "
                                + "Use Calibrate neutral in the Head pose panel while facing forward."),
                section("Camera permission and models",
                        "On macOS, allow DriverAlert or the launching terminal in System Settings → Privacy & Security → Camera. "
                                + "Restart capture after granting access. The documented model setup downloads and verifies both models. "
                                + "See docs/packaging.md for the standalone app’s model directory and installation command."),
                section("Technology and model acknowledgments",
                        "Java 25, JavaFX 25, JavaCV and Bytedeco OpenCV, Java Sound, Maven, and JUnit 5. "
                                + "Face detection uses OpenCV’s Haar frontal-face cascade. Landmark fitting uses the upstream LBF model from the GSOC2017 project."),
                section("Educational use and privacy",
                        "Use DriverAlert while seated and stationary. Tracking can fail in low light or when faces are occluded or rotated. "
                                + "The fatigue score expresses observed indicators. It provides no evidence of driving fitness. "
                                + "Optional history keeps derived measurements and events on this device."));
    }

    private static ScrollPane page(String name, VBox... sections) {
        var heading = new Label(name);
        heading.getStyleClass().add("app-title");
        var content = new VBox(12, heading);
        content.getChildren().addAll(sections);
        content.setPadding(new Insets(20, 24, 24, 24));
        var scroll = new ScrollPane(content);
        scroll.setFitToWidth(true);
        scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        scroll.getStyleClass().add("product-info");
        return scroll;
    }

    private static VBox section(String title, String explanation) {
        var name = new Label(title);
        name.getStyleClass().add("section-title");
        var copy = new Label(explanation);
        copy.getStyleClass().add("muted");
        copy.setWrapText(true);
        copy.setMaxWidth(740);
        var section = new VBox(7, name, copy);
        section.getStyleClass().add("panel");
        return section;
    }
}
