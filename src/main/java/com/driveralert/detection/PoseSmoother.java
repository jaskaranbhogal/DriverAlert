package com.driveralert.detection;

import com.driveralert.model.PoseAngles;
import java.util.concurrent.TimeUnit;

/** Source-time exponential smoothing along the shortest angular arc. */
public final class PoseSmoother {
    private PoseAngles last;
    private long timestamp;

    public PoseAngles observe(PoseAngles angles, long time, long smoothingMillis, long maxGapNanos) {
        long interval = time - timestamp;
        if (angles == null || !angles.finite() || last != null && interval <= 0) {
            reset();
            return null;
        }
        if (last == null || interval > maxGapNanos || smoothingMillis == 0) {
            last = angles;
        } else {
            double weight = -Math.expm1(-interval / (double) TimeUnit.MILLISECONDS.toNanos(smoothingMillis));
            var delta = angles.relativeTo(last);
            last = new PoseAngles(PoseAngles.wrap(last.pitch() + weight * delta.pitch()),
                    PoseAngles.wrap(last.yaw() + weight * delta.yaw()),
                    PoseAngles.wrap(last.roll() + weight * delta.roll()));
        }
        timestamp = time;
        return last;
    }

    public void reset() {
        last = null;
    }
}
