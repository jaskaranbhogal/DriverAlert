package com.driveralert.model;

import java.util.List;

public record AssessmentEvidence(Indicator indicator, double weight, double points, Availability availability,
                                 double coverage, List<Measurement> measurements) {
    public enum Availability { AVAILABLE, TRACKING_UNAVAILABLE, INSUFFICIENT_COVERAGE, DISABLED }
    public enum Indicator {
        SUSTAINED_CLOSURE("Sustained eye closure"), ROLLING_CLOSURE("Rolling eye closure"),
        YAWNING("Potential yawns"), BLINK_BEHAVIOR("Extended blink behavior"), NODS("Potential head nods");

        private final String label;

        Indicator(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }
    }

    public record Measurement(String label, double value, String unit) {}

    public AssessmentEvidence {
        measurements = List.copyOf(measurements);
    }

    public boolean available() {
        return availability == Availability.AVAILABLE;
    }
}
