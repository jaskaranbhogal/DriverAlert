package com.driveralert.model;

public record PoseAngles(double pitch, double yaw, double roll) {
    public static final PoseAngles ZERO = new PoseAngles(0, 0, 0);

    public boolean finite() {
        return Double.isFinite(pitch) && Double.isFinite(yaw) && Double.isFinite(roll);
    }

    public PoseAngles relativeTo(PoseAngles baseline) {
        return new PoseAngles(wrap(pitch - baseline.pitch), wrap(yaw - baseline.yaw), wrap(roll - baseline.roll));
    }

    public static double wrap(double degrees) {
        double wrapped = Math.IEEEremainder(degrees, 360);
        return wrapped == -180 ? 180 : wrapped;
    }
}
