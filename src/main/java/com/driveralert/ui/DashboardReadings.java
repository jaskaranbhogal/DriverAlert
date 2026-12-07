package com.driveralert.ui;

import com.driveralert.model.DriverStatus;
import com.driveralert.model.MonitoringResult;
import com.driveralert.service.MonitoringService.Snapshot;
import com.driveralert.service.MonitoringService.State;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

/** Presentation rules and the monotonic clock for the current dashboard session. */
public final class DashboardReadings {
    public static final String UNAVAILABLE = "—";

    public enum Status {
        IDLE("Inactive", "Monitoring is paused. Start a session when ready.", "neutral"),
        STARTING("Starting", "Loading the tracking models and opening the camera.", "neutral"),
        STOPPING("Stopping", "Releasing the camera.", "neutral"),
        COMPLETED("Completed", "Video analysis is complete. Open Last summary for results.", "neutral"),
        CALIBRATING("Calibrating", "Keep one face in view while measurements are collected.", "neutral"),
        MONITORING("Monitoring", "No prolonged eye closure detected.", "normal"),
        EYES_CLOSED("Eyes closed", "Measuring continuous eye closure.", "notice"),
        CAUTION("Warning", "Prolonged eye closure detected. Stay alert.", "caution"),
        WARNING("Critical alert", "Drowsiness alert. Continuous closure reached the warning duration.", "warning"),
        TRACKING_LOST("Tracking lost", "Eye activity cannot currently be measured.", "neutral"),
        ERROR("Monitoring error", "Check the selected source and restart monitoring.", "unavailable"),
        CAMERA_UNAVAILABLE("Camera unavailable", "Check the camera connection or choose a recording.", "unavailable"),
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
