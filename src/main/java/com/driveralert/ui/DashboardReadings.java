package com.driveralert.ui;

import com.driveralert.model.AssessmentLevel;
import com.driveralert.model.DistractionReading;
import com.driveralert.model.DriverStatus;
import com.driveralert.model.FatigueAssessment;
import com.driveralert.model.HeadPoseMetrics;
import com.driveralert.model.MouthMetrics;
import com.driveralert.model.OrientationStatus;
import com.driveralert.model.MonitoringResult;
import com.driveralert.service.MonitoringService.Snapshot;
import com.driveralert.service.MonitoringService.State;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

/** Presentation rules and the monotonic clock for the current dashboard session. */
public final class DashboardReadings {
    public static final String UNAVAILABLE = "—";

    public enum Status {
        IDLE("Ready to monitor", "Choose a source and start when you’re ready.", "neutral"),
        STARTING("Starting monitoring", "Opening the selected source.", "neutral"),
        STOPPING("Stopping monitoring", "Closing the selected source.", "neutral"),
        COMPLETED("Recording complete", "Review the session in History or replay the recording.", "neutral"),
        CALIBRATING("Calibrating", "Follow the instructions in Settings.", "neutral"),
        MONITORING("Monitoring", "Live observations are available.", "normal"),
        EYES_CLOSED("Eyes closed", "Continuous eye closure detected.", "caution"),
        CAUTION("Eye closure caution", "Prolonged eye closure detected.", "caution"),
        WARNING("Drowsiness warning", "Eyes have remained closed.", "warning"),
        DISTRACTION_WARNING("Inattention warning", "Sustained signs of distraction detected.", "warning"),
        FATIGUE_WARNING("Fatigue warning", "Multiple indicators suggest elevated fatigue.", "warning"),
        FATIGUE_CAUTION("Fatigue caution", "Several fatigue indicators are elevated.", "caution"),
        LIMITED_TRACKING("Limited tracking", "Some live observations are unavailable.", "neutral"),
        TRACKING_LOST("Eye tracking unavailable", "Keep your face visible to the camera.", "neutral"),
        ERROR("Monitoring error", "Check the selected source and try again.", "unavailable"),
        CAMERA_UNAVAILABLE("Camera unavailable", "Check the camera connection and permissions, then try again.", "unavailable"),
        VIDEO_UNAVAILABLE("Video unavailable", "Check the recording or choose another file.", "unavailable");

        public final String title;
        public final String detail;
        public final String style;

        Status(String title, String detail, String style) {
            this.title = title;
            this.detail = detail;
            this.style = style;
        }
    }

    private Long startedAt;

    public static MonitoringResult effectiveDetection(Snapshot snapshot, long now) {
        var detection = snapshot.detectionAt(now);
        return snapshot.state() == State.RUNNING && snapshot.isStale(now) ? detection.trackingLost() : detection;
    }

    public static Status status(State camera, DriverStatus detection, boolean cameraStale) {
        return switch (camera) {
            case IDLE -> Status.IDLE;
            case COMPLETED -> Status.COMPLETED;
            case STARTING -> cameraStale ? Status.ERROR : Status.STARTING;
            case STOPPING -> cameraStale ? Status.ERROR : Status.STOPPING;
            case FAILED -> Status.ERROR;
            case RUNNING -> switch (detection) {
                case IDLE -> Status.IDLE;
                case CALIBRATING -> Status.CALIBRATING;
                case MONITORING -> Status.MONITORING;
                case EYES_CLOSED -> Status.EYES_CLOSED;
                case CAUTION -> Status.CAUTION;
                case DROWSINESS_WARNING -> Status.WARNING;
                case TRACKING_LOST -> Status.TRACKING_LOST;
                case ERROR -> Status.ERROR;
            };
        };
    }

    public enum Tone { NORMAL, NEUTRAL, CAUTION, WARNING }
    public record Indicator(String label, Tone tone) {}

    public static Status liveStatus(State state, MonitoringResult detection, boolean stale, boolean detectionStale,
                                    boolean video, HeadPoseMetrics pose, FatigueAssessment assessment,
                                    DistractionReading distraction) {
        var status = status(state, detection.status(), stale);
        if (stale || status == Status.ERROR) return video ? Status.VIDEO_UNAVAILABLE : Status.CAMERA_UNAVAILABLE;
        if (state != State.RUNNING) return status;
        if (detectionStale) return Status.TRACKING_LOST;
        if (status == Status.WARNING) return status;
        if (distraction.warningActive()) return Status.DISTRACTION_WARNING;
        if (assessment.score().isPresent() && assessment.level() == AssessmentLevel.CRITICAL) {
            return Status.FATIGUE_WARNING;
        }
        if (status == Status.MONITORING) {
            if (!detection.eyeMetrics().trackingValid() || detection.fatigue().mouth().status() == MouthMetrics.Status.UNAVAILABLE
                    || pose.relative().isEmpty() || pose.orientation() == OrientationStatus.UNAVAILABLE) return Status.LIMITED_TRACKING;
            if (assessment.score().isPresent() && assessment.level() == AssessmentLevel.HIGH) return Status.FATIGUE_CAUTION;
        }
        return status;
    }

    public static Indicator eyes(MonitoringResult detection, boolean live) {
        if (!live) return new Indicator("Unavailable", Tone.NEUTRAL);
        if (detection.status() == DriverStatus.CALIBRATING) return new Indicator("Calibrating", Tone.NEUTRAL);
        if (!detection.eyeMetrics().trackingValid()) return new Indicator("Unavailable", Tone.NEUTRAL);
        return switch (detection.status()) {
            case MONITORING -> new Indicator("Open", Tone.NORMAL);
            case EYES_CLOSED, CAUTION -> new Indicator("Closed", Tone.CAUTION);
            case DROWSINESS_WARNING -> new Indicator("Prolonged closure", Tone.WARNING);
            default -> new Indicator("Unavailable", Tone.NEUTRAL);
        };
    }

    public static Indicator mouth(MouthMetrics.Status status, boolean live) {
        if (!live) return new Indicator("Unavailable", Tone.NEUTRAL);
        return switch (status) {
            case NORMAL -> new Indicator("Closed", Tone.NORMAL);
            case MOUTH_OPEN -> new Indicator("Open", Tone.NEUTRAL);
            case POSSIBLE_YAWN -> new Indicator("Possible yawn", Tone.CAUTION);
            case SUSTAINED_WIDE_OPENING -> new Indicator("Sustained wide opening", Tone.CAUTION);
            case UNAVAILABLE -> new Indicator("Unavailable", Tone.NEUTRAL);
        };
    }

    public static Indicator head(HeadPoseMetrics pose, boolean live) {
        if (!live || pose.relative().isEmpty()) return new Indicator("Unavailable", Tone.NEUTRAL);
        return switch (pose.orientation()) {
            case UNAVAILABLE -> new Indicator("Unavailable", Tone.NEUTRAL);
            case NEUTRAL -> new Indicator("Facing forward", Tone.NORMAL);
            case HEAD_TURNED_LEFT -> new Indicator("Turned left", pose.sustained() ? Tone.CAUTION : Tone.NEUTRAL);
            case HEAD_TURNED_RIGHT -> new Indicator("Turned right", pose.sustained() ? Tone.CAUTION : Tone.NEUTRAL);
            case HEAD_DOWN -> new Indicator("Looking down", pose.sustained() ? Tone.CAUTION : Tone.NEUTRAL);
            case HEAD_UP -> new Indicator("Looking up", pose.sustained() ? Tone.CAUTION : Tone.NEUTRAL);
            case HEAD_TILTED -> new Indicator("Head tilted", pose.sustained() ? Tone.CAUTION : Tone.NEUTRAL);
        };
    }

    public static String ear(boolean valid, double value) {
        return valid ? String.format(Locale.ROOT, "%.3f", value) : UNAVAILABLE;
    }

    public static String metric(boolean live, double value, String format) {
        return live && Double.isFinite(value) ? String.format(Locale.ROOT, format, value) : UNAVAILABLE;
    }

    public static String fps(boolean live, double value) {
        return live && value > 0 ? String.format(Locale.ROOT, "%.1f fps", value) : UNAVAILABLE;
    }

    public void begin(long now) {
        startedAt = now;
    }

    public long seconds(State state, long now) {
        if (state != State.STARTING && state != State.RUNNING) {
            startedAt = null;
        }
        return startedAt == null ? -1 : TimeUnit.NANOSECONDS.toSeconds(Math.max(0, now - startedAt));
    }

    public static String duration(long seconds) {
        if (seconds < 0) {
            return UNAVAILABLE;
        }
        if (seconds >= 3600) {
            return String.format(Locale.ROOT, "%d:%02d:%02d", seconds / 3600, seconds / 60 % 60, seconds % 60);
        }
        return String.format(Locale.ROOT, "%02d:%02d", seconds / 60, seconds % 60);
    }
}
