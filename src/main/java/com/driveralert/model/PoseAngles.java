package com.driveralert.model;

public record PoseAngles(double pitch, double yaw, double roll) {
    public static final PoseAngles ZERO = new PoseAngles(0, 0, 0);

    public boolean finite() {
        return Double.isFinite(pitch) && Double.isFinite(yaw) && Double.isFinite(roll);
    }

    public PoseAngles relativeTo(PoseAngles baseline) {
        return new PoseAngles(wrap(pitch - baseline.pitch), wrap(yaw - baseline.yaw), wrap(roll - baseline.roll));
    }

    /** Express a measured rotation in the coordinate frame of a calibrated neutral head. */
    public PoseAngles inNeutralFrame(PoseAngles neutral) {
        if (equals(neutral)) {
            return ZERO;
        }
        double[][] reference = neutral.rotation();
        double[][] current = rotation();
        double r00 = relativeEntry(reference, current, 0, 0);
        double r10 = relativeEntry(reference, current, 1, 0);
        double r20 = relativeEntry(reference, current, 2, 0);
        double r21 = relativeEntry(reference, current, 2, 1);
        double r22 = relativeEntry(reference, current, 2, 2);
        return new PoseAngles(Math.toDegrees(Math.atan2(r21, r22)),
                Math.toDegrees(Math.atan2(-r20, Math.hypot(r00, r10))),
                Math.toDegrees(Math.atan2(r10, r00)));
    }

    private double[][] rotation() {
        double cp = Math.cos(Math.toRadians(pitch));
        double sp = Math.sin(Math.toRadians(pitch));
        double cy = Math.cos(Math.toRadians(yaw));
        double sy = Math.sin(Math.toRadians(yaw));
        double cr = Math.cos(Math.toRadians(roll));
        double sr = Math.sin(Math.toRadians(roll));
        // Same axis order as the landmark estimator: Rz(roll) Ry(yaw) Rx(pitch).
        return new double[][] {
            {cr * cy, cr * sy * sp - sr * cp, cr * sy * cp + sr * sp},
            {sr * cy, sr * sy * sp + cr * cp, sr * sy * cp - cr * sp},
            {-sy, cy * sp, cy * cp}
        };
    }

    private static double relativeEntry(double[][] neutral, double[][] current, int row, int col) {
        return neutral[0][row] * current[0][col] + neutral[1][row] * current[1][col]
                + neutral[2][row] * current[2][col];
    }

    public static double wrap(double degrees) {
        double wrapped = Math.IEEEremainder(degrees, 360);
        return wrapped == -180 ? 180 : wrapped;
    }
}
