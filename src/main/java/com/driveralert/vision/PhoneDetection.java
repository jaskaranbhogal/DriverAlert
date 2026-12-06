package com.driveralert.vision;

public record PhoneDetection(double left, double top, double right, double bottom, double confidence) {
    double overlap(PhoneDetection other) {
        double area = Math.max(0, Math.min(right, other.right) - Math.max(left, other.left))
                * Math.max(0, Math.min(bottom, other.bottom) - Math.max(top, other.top));
        return area / ((right - left) * (bottom - top)
                + (other.right - other.left) * (other.bottom - other.top) - area);
    }
}
