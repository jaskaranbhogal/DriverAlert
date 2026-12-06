package com.driveralert.analytics;

import java.util.Map;
import java.util.Objects;
import java.util.UUID;

public record SessionEvent(UUID id, Type type, long timeMillis, Long durationMillis, State state,
                           Map<String, Double> measurements, String detail, SessionRecord.Configuration configuration) {
    public enum Category { EYES, MOUTH, POSE, ASSESSMENT, TRACKING, CONFIGURATION, DISTRACTION }
    public enum State { COMPLETED, CONFIRMED, INTERRUPTED, TRANSITION }
    public enum Type {
        BLINK(Category.EYES, "Completed blink"),
        EXTENDED_CLOSURE(Category.EYES, "Eye closure exceeded the normal blink duration"),
        EAR_CAUTION(Category.EYES, "Eye closure reached the caution duration"),
        EAR_WARNING(Category.EYES, "Eye closure reached the warning duration"),
        YAWN(Category.MOUTH, "Confirmed potential yawn"),
        HEAD_NOD(Category.POSE, "Completed potential head nod"),
        SUSTAINED_ORIENTATION(Category.POSE, "Head orientation reached the sustained duration"),
        ASSESSMENT_LEVEL(Category.ASSESSMENT, "Assessment band changed"),
        COMBINED_NOTIFICATION(Category.ASSESSMENT, "Combined assessment notification"),
        TRACKING_LOST(Category.TRACKING, "Eye observation became unavailable"),
        TRACKING_RECOVERED(Category.TRACKING, "Reliable eye observation resumed"),
        EAR_CALIBRATION(Category.CONFIGURATION, "Personalized EAR calibration completed"),
        POSE_CALIBRATION(Category.CONFIGURATION, "Neutral pose calibration completed"),
        GAZE_AWAY(Category.DISTRACTION, "Sustained gaze deviation"),
        GAZE_DOWN(Category.DISTRACTION, "Sustained downward gaze"),
        DISTRACTION_ORIENTATION(Category.DISTRACTION, "Sustained head deviation"),
        SUSTAINED_PHONE(Category.DISTRACTION, "Sustained visible phone"),
        PHONE_RELATED(Category.DISTRACTION, "Potential phone-related distraction"),
        DISTRACTION_WARNING(Category.DISTRACTION, "Experimental distraction warning"),
        GAZE_CALIBRATION(Category.CONFIGURATION, "Forward gaze calibration completed"),
        SETTINGS_CHANGED(Category.CONFIGURATION, "Applied detection configuration changed");

        private final Category category;
        private final String explanation;
        Type(Category category, String explanation) {
            this.category = category;
            this.explanation = explanation;
        }
        public Category category() { return category; }
        public String explanation() { return explanation; }
    }

    public SessionEvent {
        Objects.requireNonNull(id);
        Objects.requireNonNull(type);
        Objects.requireNonNull(state);
        Objects.requireNonNull(detail);
        measurements = Map.copyOf(measurements);
        if (timeMillis < 0 || durationMillis != null && durationMillis < 0
                || detail.length() > 160 || measurements.size() > 24
                || measurements.values().stream().anyMatch(value -> !Double.isFinite(value))
                || (type == Type.SETTINGS_CHANGED) != (configuration != null)) {
            throw new IllegalArgumentException("Invalid session event.");
        }
    }
}
