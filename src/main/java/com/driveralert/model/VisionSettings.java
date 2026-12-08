package com.driveralert.model;

public record VisionSettings(Provider provider, boolean lighting, boolean denseOverlay, boolean irisOverlay,
                             boolean detectPhones, boolean phoneOverlay, double phoneConfidence,
                             long phoneIntervalMillis, boolean trackingDebug) {
    public VisionSettings(Provider provider, boolean lighting, boolean denseOverlay, boolean irisOverlay,
                          boolean detectPhones, boolean phoneOverlay, double phoneConfidence, long phoneIntervalMillis) {
        this(provider, lighting, denseOverlay, irisOverlay, detectPhones, phoneOverlay, phoneConfidence,
                phoneIntervalMillis, false);
    }
    public enum Provider { AUTO, LEGACY, MODERN }

    public VisionSettings {
        java.util.Objects.requireNonNull(provider);
        if (!Double.isFinite(phoneConfidence) || phoneConfidence < .05 || phoneConfidence > 1
                || phoneIntervalMillis < 100 || phoneIntervalMillis > 2000) {
            throw new IllegalArgumentException("Use phone confidence 0.05–1 and an interval of 100–2,000 ms.");
        }
    }

    public static VisionSettings defaults() {
        return new VisionSettings(Provider.AUTO, false, false, false, true, false, .35, 350);
    }
}
