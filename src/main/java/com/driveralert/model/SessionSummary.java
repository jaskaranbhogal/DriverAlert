package com.driveralert.model;

import com.driveralert.capture.InputSource;
import java.util.OptionalLong;

/** Completed session, retained in memory until another session completes. */
public record SessionSummary(InputSource.Type source, long wallMillis, OptionalLong mediaMillis,
                             int blinks, int cautions, int warnings, OptionalLong longestClosureMillis,
                             double averageFps, OptionalLong validTrackingMillis, OptionalLong unavailableTrackingMillis,
                             double trackingCoverage, DetectionProfile profile, boolean thresholdsChanged,
                             boolean estimatedMediaTiming) {}
