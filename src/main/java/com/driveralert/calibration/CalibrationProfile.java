package com.driveralert.calibration;

import com.driveralert.detection.MouthCalibration.Thresholds;
import com.driveralert.model.Point2D;
import com.driveralert.model.PoseAngles;
import com.driveralert.model.VisionSettings.Provider;
import java.time.Instant;
import java.util.Objects;

/** Scalar baselines for one verified facial model combination. */
public record CalibrationProfile(Provider provider, String modelVersion, Eye eyes, Mouth mouth, Pose pose, Gaze gaze) {
    public enum Step {
        EYES("Eyes (EAR)", "Face the camera and keep both eyes naturally open for five seconds."),
        MOUTH("Mouth (MAR)", "Capture three distinct mouth positions."),
        POSE("Neutral head pose", "Face forward and hold your head still for five seconds."),
        GAZE("Forward gaze", "Hold your head still and look at the camera for two seconds.");

        private final String label;
        private final String instruction;

        Step(String label, String instruction) {
            this.label = label;
            this.instruction = instruction;
        }

        public String label() { return label; }
        public String instruction() { return instruction; }
    }

    public CalibrationProfile {
        Objects.requireNonNull(provider);
        Objects.requireNonNull(modelVersion);
        if (provider == Provider.AUTO || modelVersion.isBlank() || gaze != null && provider != Provider.MODERN) {
            throw new IllegalArgumentException("Invalid calibration provider or model version.");
        }
    }

    public record Eye(double baseline, String calibratedAt) {
        public Eye {
            check(baseline, .10, .80);
            Instant.parse(calibratedAt);
        }
    }

    public record Mouth(Thresholds thresholds, String calibratedAt) {
        public Mouth {
            check(thresholds.close(), 0, 2);
            if (thresholds.close() <= 0) throw new IllegalArgumentException("Invalid mouth closing threshold.");
            check(thresholds.wide(), 0, 2);
            if (!(thresholds.close() < thresholds.open() && thresholds.open() < thresholds.wide())) {
                throw new IllegalArgumentException("Invalid calibrated mouth thresholds.");
            }
            Instant.parse(calibratedAt);
        }
    }

    public record Pose(PoseAngles neutral, String calibratedAt) {
        public Pose {
            check(neutral.pitch(), -180, 180);
            check(neutral.yaw(), -180, 180);
            check(neutral.roll(), -180, 180);
            Instant.parse(calibratedAt);
        }
    }

    public record Gaze(Point2D neutral, String calibratedAt) {
        public Gaze {
            check(neutral.x(), -1, 1);
            check(neutral.y(), -1, 1);
            Instant.parse(calibratedAt);
        }
    }

    public boolean has(Step step) {
        return switch (step) {
            case EYES -> eyes != null;
            case MOUTH -> mouth != null;
            case POSE -> pose != null;
            case GAZE -> gaze != null;
        };
    }

    public CalibrationProfile withEyes(Eye value) {
        return new CalibrationProfile(provider, modelVersion, value, mouth, pose, gaze);
    }

    public CalibrationProfile withMouth(Mouth value) {
        return new CalibrationProfile(provider, modelVersion, eyes, value, pose, gaze);
    }

    public CalibrationProfile withPose(Pose value) {
        return new CalibrationProfile(provider, modelVersion, eyes, mouth, value, gaze);
    }

    public CalibrationProfile withGaze(Gaze value) {
        return new CalibrationProfile(provider, modelVersion, eyes, mouth, pose, value);
    }

    private static void check(double value, double minimum, double maximum) {
        if (!Double.isFinite(value) || value < minimum || value > maximum) {
            throw new IllegalArgumentException("Calibration value out of range.");
        }
    }
}
