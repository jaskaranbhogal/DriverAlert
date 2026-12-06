package com.driveralert.model;

public record VisionStatus(VisionSettings.Provider active, String version, String detail,
                           boolean modernInstalled, boolean phoneInstalled, boolean phoneReady,
                           double quality, long faceNanos, long objectNanos) {
    public static VisionStatus idle(boolean modern, boolean phone) {
        return new VisionStatus(null, "", "No active provider", modern, phone, false, Double.NaN, 0, 0);
    }

    public VisionStatus stale() {
        return new VisionStatus(active, version, detail, modernInstalled, phoneInstalled, phoneReady,
                Double.NaN, 0, 0);
    }
}
