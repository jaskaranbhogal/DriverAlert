package com.driveralert.util;

import java.io.IOException;
import java.util.Properties;

public final class AppVersion {
    private AppVersion() {}

    public static String current() {
        try (var stream = AppVersion.class.getResourceAsStream("/driveralert-version.properties")) {
            var properties = new Properties();
            if (stream != null) {
                properties.load(stream);
            }
            String version = properties.getProperty("version", "");
            return version.matches("[0-9][0-9A-Za-z.+-]{0,39}") ? version : "0-dev";
        } catch (IOException e) {
            return "0-dev";
        }
    }
}
