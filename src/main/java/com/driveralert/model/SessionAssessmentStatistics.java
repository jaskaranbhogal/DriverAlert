package com.driveralert.model;

import com.driveralert.model.AssessmentEvidence.Indicator;
import java.util.List;
import java.util.Map;
import java.util.OptionalDouble;

public record SessionAssessmentStatistics(OptionalDouble averageScore, OptionalDouble maximumScore,
                                          Map<AssessmentLevel, Long> levelMillis, long insufficientMillis,
                                          int combinedNotifications, int directEarWarnings, double fullCoverage,
                                          List<Indicator> dominantIndicators, AssessmentSettings settings,
                                          boolean settingsChanged) {
    public SessionAssessmentStatistics {
        levelMillis = Map.copyOf(levelMillis);
        dominantIndicators = List.copyOf(dominantIndicators);
    }

    public static SessionAssessmentStatistics empty(AssessmentSettings settings, int earWarnings) {
        return new SessionAssessmentStatistics(OptionalDouble.empty(), OptionalDouble.empty(), Map.of(),
                0, 0, earWarnings, Double.NaN, List.of(), settings, false);
    }
}
