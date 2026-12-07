package com.driveralert.ui;

import com.driveralert.util.AppVersion;
import javafx.scene.control.ScrollPane;

import static com.driveralert.ui.WorkspaceCards.*;

public final class ProductInfoView {
    private ProductInfoView() {}

    public static ScrollPane about() {
        return page(header("About", "Real-time drowsiness and distraction monitoring"),
                card("DriverAlert",
                        text("A desktop workspace for observing alertness indicators and reviewing session events.", "muted"),
                        text("Version " + AppVersion.current() + " · Jaskaran Bhogal and Dev Mondal", "meta")),
                columns(50,
                        card("Built for desktop",
                                text("JavaFX · JavaCV / OpenCV · ONNX Runtime", "muted"),
                                text("Model inference and video processing run locally.", "muted")),
                        card("Signals and session review",
                                text("Inspect eye and mouth geometry, head pose, experimental gaze and visible phones. "
                                        + "Saved sessions retain measurements and events on this device.", "muted"))),
                card("Educational use",
                        text("Use DriverAlert while seated and stationary. Low light, occlusion, and face orientation can "
                                + "interrupt tracking. Observed indicators cannot establish driving fitness.", "muted")));
    }
}
