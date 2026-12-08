package com.driveralert.vision;

/** Keeps crop geometry only. Every published landmark still requires fresh inference. */
final class FaceTrack {
    private FaceRegion region;
    private FaceRegion latestFit;
    private long fittedAt;
    private long detectedAt;
    private boolean hasDetection;
    private boolean uncertain;

    FaceRegion crop() { return region; }
    boolean recovering() { return uncertain && region != null; }

    boolean shouldDetect(long time) {
        long interval = uncertain ? 100_000_000 : 300_000_000;
        return region == null || !hasDetection || time - detectedAt >= interval;
    }

    boolean ambiguous(long detections) {
        if (detections <= 1) return false;
        reset();
        return true;
    }

    void detected(long time) {
        detectedAt = time;
        hasDetection = true;
    }

    void fitted(FaceRegion fit, double presence, long time) {
        long dt = time - fittedAt;
        boolean continuous = latestFit != null && dt > 0 && dt <= 200_000_000 && latestFit.agrees(fit);
        double motion = continuous ? Math.hypot(fit.x() - latestFit.x(), fit.y() - latestFit.y()) / fit.side() * 1e9 / dt : 0;
        double roll = continuous ? Math.abs(Math.IEEEremainder(fit.angle() - latestFit.angle(), 2 * Math.PI)) * 1e9 / dt : 0;
        double zoom = continuous ? Math.abs(Math.log(fit.side() / latestFit.side())) * 1e9 / dt : 0;
        uncertain = presence < .85 || motion > .8 || roll > 1.2 || zoom > .8;
        region = continuous ? region.blend(fit, -Math.expm1(-dt / 42_000_000.0)) : fit;
        latestFit = fit;
        fittedAt = time;
    }

    void missed(long time) {
        uncertain = true;
        hasDetection = false;
        if (region != null && time - fittedAt > 180_000_000) reset();
    }

    void reset() {
        region = null;
        latestFit = null;
        hasDetection = false;
        uncertain = false;
    }
}
