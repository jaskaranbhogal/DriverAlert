package com.driveralert.model;

public record VisionStatus(VisionSettings.Provider active, String version, String detail,
                           boolean modernInstalled, boolean phoneInstalled, boolean phoneReady,
                           double quality, long faceNanos, long objectNanos, Features features) {
    public record Features(boolean face, boolean leftEye, boolean rightEye, double mouthConfidence,
                           boolean pose, boolean iris, double rawMouth, double detectorConfidence,
                           double meshPresence, String rejection) {
        public static final Features EMPTY = new Features(false, false, false, Double.NaN, false, false,
                Double.NaN, Double.NaN, Double.NaN, "");
    }

    public VisionStatus(VisionSettings.Provider active, String version, String detail, boolean modernInstalled,
                        boolean phoneInstalled, boolean phoneReady, double quality, long faceNanos, long objectNanos) {
        this(active, version, detail, modernInstalled, phoneInstalled, phoneReady, quality, faceNanos, objectNanos,
                Features.EMPTY);
    }

    public static VisionStatus idle(boolean modern, boolean phone) {
        return new VisionStatus(null, "", "No active provider", modern, phone, false, Double.NaN, 0, 0);
    }

    public VisionStatus withPoseAvailable(boolean available) {
        var current = features;
        if (current.pose() == available) return this;
        return new VisionStatus(active, version, detail, modernInstalled, phoneInstalled, phoneReady, quality,
                faceNanos, objectNanos, new Features(current.face(), current.leftEye(), current.rightEye(),
                current.mouthConfidence(), available, current.iris(), current.rawMouth(), current.detectorConfidence(),
                current.meshPresence(), current.rejection()));
    }

    public VisionStatus stale() {
        return new VisionStatus(active, version, detail, modernInstalled, phoneInstalled, phoneReady,
                Double.NaN, 0, 0);
    }
}
