package com.driveralert.vision;

/** Detects an abrupt subject-box change without predicting or carrying forward any landmarks. */
public final class FaceContinuity {
    public record Box(double centerX, double centerY, double scale) {
        public Box {
            if (!Double.isFinite(centerX) || !Double.isFinite(centerY) || !(scale > 0)
                    || !Double.isFinite(scale)) {
                throw new IllegalArgumentException("Expected a finite face rectangle.");
            }
        }
    }

    private Box previous;
    private long timestamp;

    public boolean observe(Box box, long time, long maximumGap) {
        if (box == null) {
            previous = null;
            return false;
        }
        Box last = previous;
        long gap = time - timestamp;
        previous = box;
        timestamp = time;
        if (last == null || gap > maximumGap) return true;
        if (gap <= 0) {
            previous = null;
            return false;
        }
        double ratio = Math.max(box.scale(), last.scale()) / Math.min(box.scale(), last.scale());
        double shift = Math.hypot(box.centerX() - last.centerX(), box.centerY() - last.centerY());
        return ratio <= 2 && shift <= .70 * Math.max(box.scale(), last.scale());
    }
}
