package com.driveralert.capture;

import java.nio.file.Path;
import java.util.Objects;

public record InputSource(Type type, Path path) {
    public enum Type { WEBCAM, VIDEO }

    public InputSource {
        Objects.requireNonNull(type);
        if (type == Type.VIDEO) {
            path = Objects.requireNonNull(path).toAbsolutePath().normalize();
        } else if (path != null) {
            throw new IllegalArgumentException("A webcam source has no file path.");
        }
    }

    public static InputSource webcam() {
        return new InputSource(Type.WEBCAM, null);
    }

    public static InputSource video(Path path) {
        return new InputSource(Type.VIDEO, path);
    }

    public boolean isVideo() {
        return type == Type.VIDEO;
    }
}
