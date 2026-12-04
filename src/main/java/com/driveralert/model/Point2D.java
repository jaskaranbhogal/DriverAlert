package com.driveralert.model;

public record Point2D(double x, double y) {
    public double distanceTo(Point2D other) {
        return Math.hypot(x - other.x(), y - other.y());
    }
}
