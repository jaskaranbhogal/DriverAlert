package com.driveralert.model;

import com.driveralert.capture.InputSource;
import java.util.OptionalLong;

/** Completed session, retained in memory until another session completes. */
public record SessionSummary(InputSource.Type source, long wallMillis, OptionalLong mediaMillis,
                             int blinks, int cautions, int warnings, OptionalLong longestClosureMillis,
                             double averageFps, OptionalLong validTrackingMillis, OptionalLong unavailableTrackingMillis,
                             double trackingCoverage, DetectionProfile profile, boolean thresholdsChanged,
                             boolean estimatedMediaTiming, SessionFatigueStatistics fatigue, SessionPoseStatistics pose,
                             SessionAssessmentStatistics assessment) {
    public SessionSummary(InputSource.Type source, long wallMillis, OptionalLong mediaMillis,
                          int blinks, int cautions, int warnings, OptionalLong longestClosureMillis,
                          double averageFps, OptionalLong validTrackingMillis, OptionalLong unavailableTrackingMillis,
                          double trackingCoverage, DetectionProfile profile, boolean thresholdsChanged,
                          boolean estimatedMediaTiming) {
        this(source, wallMillis, mediaMillis, blinks, cautions, warnings, longestClosureMillis, averageFps,
                validTrackingMillis, unavailableTrackingMillis, trackingCoverage, profile, thresholdsChanged,
                estimatedMediaTiming, SessionFatigueStatistics.empty(), SessionPoseStatistics.empty());
    }

    public SessionSummary(InputSource.Type source, long wallMillis, OptionalLong mediaMillis,
                          int blinks, int cautions, int warnings, OptionalLong longestClosureMillis,
                          double averageFps, OptionalLong validTrackingMillis, OptionalLong unavailableTrackingMillis,
                          double trackingCoverage, DetectionProfile profile, boolean thresholdsChanged,
                          boolean estimatedMediaTiming, SessionFatigueStatistics fatigue) {
        this(source, wallMillis, mediaMillis, blinks, cautions, warnings, longestClosureMillis, averageFps,
                validTrackingMillis, unavailableTrackingMillis, trackingCoverage, profile, thresholdsChanged,
                estimatedMediaTiming, fatigue, SessionPoseStatistics.empty());
    }

    public SessionSummary(InputSource.Type source, long wallMillis, OptionalLong mediaMillis,
                          int blinks, int cautions, int warnings, OptionalLong longestClosureMillis,
                          double averageFps, OptionalLong validTrackingMillis, OptionalLong unavailableTrackingMillis,
                          double trackingCoverage, DetectionProfile profile, boolean thresholdsChanged,
                          boolean estimatedMediaTiming, SessionFatigueStatistics fatigue, SessionPoseStatistics pose) {
        this(source, wallMillis, mediaMillis, blinks, cautions, warnings, longestClosureMillis, averageFps,
                validTrackingMillis, unavailableTrackingMillis, trackingCoverage, profile, thresholdsChanged,
                estimatedMediaTiming, fatigue, pose, SessionAssessmentStatistics.empty(AssessmentSettings.defaults(), warnings));
    }
}
