package com.driveralert.assessment;

import com.driveralert.model.AssessmentLevel;
import com.driveralert.model.AssessmentSettings;
import com.driveralert.model.DriverStatus;
import com.driveralert.model.DistractionReading;
import com.driveralert.model.FatigueAssessment;
import java.util.concurrent.TimeUnit;

/** Source-time notification episodes and precedence for the single playback worker. */
public final class AlertCoordinator {
    public enum Signal { SILENT, DISTRACTION, COMBINED, DIRECT_EAR }

    private boolean issuedInEpisode;
    private boolean active;
    private long lastIssued;
    private int count;

    void observe(AssessmentLevel level, AssessmentLevel scoreBand, DriverStatus status,
                 long time, AssessmentSettings settings) {
        if (!eligible(level, settings)) {
            breakEpisode();
            return;
        }
        if (status == DriverStatus.DROWSINESS_WARNING) {
            active = false;
            return;
        }
        if (!issuedInEpisode && eligible(scoreBand, settings) && (count == 0
                || time - lastIssued >= TimeUnit.MILLISECONDS.toNanos(settings.notificationCooldownMillis()))) {
            lastIssued = time;
            count++;
            issuedInEpisode = true;
            active = true;
        }
    }

    private static boolean eligible(AssessmentLevel level, AssessmentSettings settings) {
        return level == AssessmentLevel.CRITICAL || level == AssessmentLevel.HIGH && settings.notifyHigh();
    }

    void breakEpisode() {
        issuedInEpisode = false;
        active = false;
    }

    boolean active() { return active; }
    int count() { return count; }

    public static Signal signal(DriverStatus status, FatigueAssessment assessment,
                                DistractionReading distraction, boolean distractionAudio) {
        var priority = signal(status, assessment);
        return priority == Signal.SILENT && distractionAudio && distraction.warningActive()
                ? Signal.DISTRACTION : priority;
    }

    public static Signal signal(DriverStatus status, FatigueAssessment assessment) {
        if (status == DriverStatus.DROWSINESS_WARNING) return Signal.DIRECT_EAR;
        return assessment.notificationActive() && assessment.score().isPresent() && assessment.settings().combinedAudio()
                ? Signal.COMBINED : Signal.SILENT;
    }
}
