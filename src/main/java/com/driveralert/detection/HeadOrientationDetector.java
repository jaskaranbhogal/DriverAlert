package com.driveralert.detection;

import com.driveralert.model.HeadPoseSettings;
import com.driveralert.model.OrientationStatus;
import com.driveralert.model.PoseAngles;
import java.util.OptionalLong;
import java.util.concurrent.TimeUnit;

public final class HeadOrientationDetector {
    private static final double RECOVERY_RATIO = .75;
    private OrientationStatus status = OrientationStatus.UNAVAILABLE;
    private long began;
    private long previous;
    private boolean sustained;
    private int events;
    private int left;
    private int right;
    private long longest = -1;

    public record Reading(OrientationStatus status, boolean sustained, long durationMillis,
                          long validNanos, long nonNeutralNanos) {}

    public Reading observe(PoseAngles angles, long timestamp, long maxGap, HeadPoseSettings settings) {
        boolean tracked = status != OrientationStatus.UNAVAILABLE;
        long delta = timestamp - previous;
        if (angles == null || !angles.finite() || tracked && delta <= 0) {
            breakObservation();
            return new Reading(status, false, 0, 0, 0);
        }
        if (tracked && delta > maxGap) {
            breakObservation();
            tracked = false;
        }
        long valid = tracked ? delta : 0;
        long nonNeutral = status.nonNeutral() ? valid : 0;
        if (sustained) {
            longest = Math.max(longest, timestamp - began);
        }

        OrientationStatus next = classify(angles, settings);
        if (next != status) {
            status = next;
            began = timestamp;
            sustained = false;
        }
        previous = timestamp;
        long duration = status.nonNeutral() ? timestamp - began : 0;
        if (status.nonNeutral() && duration >= TimeUnit.MILLISECONDS.toNanos(settings.sustainedMillis())) {
            if (!sustained) {
                sustained = true;
                events++;
                left += status == OrientationStatus.HEAD_TURNED_LEFT ? 1 : 0;
                right += status == OrientationStatus.HEAD_TURNED_RIGHT ? 1 : 0;
            }
            longest = Math.max(longest, duration);
        }
        return new Reading(status, sustained, TimeUnit.NANOSECONDS.toMillis(duration), valid, nonNeutral);
    }

    private OrientationStatus classify(PoseAngles angles, HeadPoseSettings settings) {
        double yaw = angles.yaw() / settings.turnDegrees();
        double pitch = angles.pitch() / settings.pitchDegrees();
        double roll = Math.abs(angles.roll()) / settings.tiltDegrees();
        double held = switch (status) {
            case HEAD_TURNED_LEFT -> -yaw;
            case HEAD_TURNED_RIGHT -> yaw;
            case HEAD_DOWN -> pitch;
            case HEAD_UP -> -pitch;
            case HEAD_TILTED -> roll;
            default -> 0;
        };
        if (held >= RECOVERY_RATIO) {
            return status;
        }
        if (Math.abs(yaw) >= Math.max(1, Math.max(Math.abs(pitch), roll))) {
            return yaw < 0 ? OrientationStatus.HEAD_TURNED_LEFT : OrientationStatus.HEAD_TURNED_RIGHT;
        }
        if (Math.abs(pitch) >= Math.max(1, roll)) {
            return pitch < 0 ? OrientationStatus.HEAD_UP : OrientationStatus.HEAD_DOWN;
        }
        return roll >= 1 ? OrientationStatus.HEAD_TILTED : OrientationStatus.NEUTRAL;
    }

    public void breakObservation() {
        status = OrientationStatus.UNAVAILABLE;
        sustained = false;
    }

    public int events() { return events; }
    public int leftTurns() { return left; }
    public int rightTurns() { return right; }

    public OptionalLong longestSustainedMillis() {
        return longest < 0 ? OptionalLong.empty() : OptionalLong.of(TimeUnit.NANOSECONDS.toMillis(longest));
    }
}
