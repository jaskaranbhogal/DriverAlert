package com.driveralert.model;

public enum OrientationStatus {
    UNAVAILABLE, NEUTRAL, HEAD_TURNED_LEFT, HEAD_TURNED_RIGHT, HEAD_DOWN, HEAD_UP, HEAD_TILTED;

    public boolean nonNeutral() {
        return this != NEUTRAL && this != UNAVAILABLE;
    }
}
