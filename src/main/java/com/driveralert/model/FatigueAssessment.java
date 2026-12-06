package com.driveralert.model;

import java.util.List;
import java.util.OptionalDouble;

public record FatigueAssessment(AssessmentSettings settings, AssessmentLevel level, OptionalDouble score,
                                double observedPoints, double availableWeight, double possibleMaximum,
                                List<AssessmentEvidence> evidence, List<Reason> reasons,
                                long timestampNanos, long segment, int notifications, boolean notificationActive) {
    public enum Reason {
        EYE_CAUTION("Eye closure reached the configured caution duration."),
        DIRECT_EAR_WARNING("The independent eye-closure warning is active."),
        WINDOW_WARMUP("Collecting reliable observations for the evidence window."),
        INCOMPLETE_EVIDENCE("Some indicators are unavailable. The displayed range includes their unresolved points."),
        TRANSITION_PENDING("Waiting for the assessment level to stabilize."),
        STALE("Current assessment unavailable because the latest observation expired.");

        private final String message;

        Reason(String message) {
            this.message = message;
        }

        public String message() {
            return message;
        }
    }

    public FatigueAssessment {
        evidence = List.copyOf(evidence);
        reasons = List.copyOf(reasons);
    }

    public static FatigueAssessment idle(AssessmentSettings settings, long timestamp) {
        return new FatigueAssessment(settings, AssessmentLevel.IDLE, OptionalDouble.empty(), 0, 0, 100,
                List.of(), List.of(), timestamp, 0, 0, false);
    }

    public FatigueAssessment withoutObservation(AssessmentSettings next, AssessmentLevel nextLevel, Reason reason) {
        return new FatigueAssessment(next, nextLevel, OptionalDouble.empty(), 0, 0, 100, List.of(),
                reason == null ? List.of() : List.of(reason), timestampNanos, segment, notifications, false);
    }
}
