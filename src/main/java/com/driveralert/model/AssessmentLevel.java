package com.driveralert.model;

public enum AssessmentLevel {
    IDLE("Idle"), CALIBRATING("Calibrating"), COLLECTING_DATA("Collecting data"),
    INSUFFICIENT_DATA("Insufficient evidence"), LOW("Low observed indicators"),
    ELEVATED("Elevated indicators"), HIGH("High indicators"), CRITICAL("Critical indicators");

    private final String label;

    AssessmentLevel(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }

    public boolean scored() {
        return ordinal() >= LOW.ordinal();
    }
}
