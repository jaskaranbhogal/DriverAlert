package com.driveralert.storage;

import java.nio.file.Path;
import java.util.Locale;

public final class AppData {
    private AppData() {}

    public static Path directory() {
        String override = System.getProperty("driveralert.dataDir", System.getenv("DRIVERALERT_DATA_DIR"));
        if (override != null && !override.isBlank()) {
            return Path.of(override);
        }
        Path home = Path.of(System.getProperty("user.home"));
        String os = System.getProperty("os.name").toLowerCase(Locale.ROOT);
        if (os.contains("mac")) {
            return home.resolve("Library/Application Support/DriverAlert");
        }
        if (os.startsWith("windows")) {
            String local = System.getenv("LOCALAPPDATA");
            return (local == null || local.isBlank() ? home.resolve("AppData/Local") : Path.of(local))
                    .resolve("DriverAlert");
        }
        String xdg = System.getenv("XDG_DATA_HOME");
        Path local = xdg != null && Path.of(xdg).isAbsolute() ? Path.of(xdg) : home.resolve(".local/share");
        return local.resolve("driveralert");
    }

    public static Path modelDirectory() {
        String override = System.getProperty("driveralert.modelsDir", System.getenv("DRIVERALERT_MODELS_DIR"));
        if (override != null && !override.isBlank()) {
            return Path.of(override);
        }
        if (!Boolean.getBoolean("driveralert.bundle") && java.nio.file.Files.isDirectory(Path.of("models"))) {
            return Path.of("models");
        }
        return directory().resolve("models");
    }
}
