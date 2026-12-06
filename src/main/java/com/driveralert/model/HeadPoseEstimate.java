package com.driveralert.model;

public record HeadPoseEstimate(PoseAngles angles, double normalizedError, Axes axes) {
    public record Axes(Point2D origin, Point2D x, Point2D y, Point2D z) {}
}
