package com.driveralert.assessment;

import com.driveralert.model.AssessmentEvidence.Indicator;
import com.driveralert.model.AssessmentLevel;
import com.driveralert.model.AssessmentSettings;
import com.driveralert.model.FatigueAssessment;
import com.driveralert.model.SessionAssessmentStatistics;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.Map;
import java.util.OptionalDouble;
import java.util.concurrent.TimeUnit;

final class AssessmentSessionStatistics {
    private final Map<AssessmentLevel, Long> durations = new EnumMap<>(AssessmentLevel.class);
    private final double[] contributions = new double[Indicator.values().length];
    private FatigueAssessment previous;
    private AssessmentSettings settings;
    private boolean settingsChanged;
    private long fullNanos;
    private double weightedScore;
    private double maximum = Double.NaN;

    AssessmentSessionStatistics(AssessmentSettings settings) {
        this.settings = settings;
    }

    void observe(FatigueAssessment current, long interval, boolean boundary) {
        settingsChanged |= !settings.equals(current.settings());
        settings = current.settings();
        if (current.score().isPresent()) {
            double score = current.score().getAsDouble();
            maximum = Double.isNaN(maximum) ? score : Math.max(maximum, score);
        }
        if (previous != null && interval > 0 && !boundary) {
            durations.merge(previous.level(), interval, Long::sum);
            if (previous.score().isPresent() && current.score().isPresent()) {
                fullNanos += interval;
                weightedScore += previous.score().getAsDouble() * interval;
                for (var evidence : previous.evidence()) {
                    contributions[evidence.indicator().ordinal()] += evidence.points() * interval;
                }
            }
        }
        previous = current;
    }

    SessionAssessmentStatistics finish(long span, boolean coverageAvailable, int directEarWarnings) {
        var millis = new EnumMap<AssessmentLevel, Long>(AssessmentLevel.class);
        durations.forEach((level, nanos) -> millis.put(level, TimeUnit.NANOSECONDS.toMillis(nanos)));
        double highest = Arrays.stream(contributions).max().orElse(0);
        var dominant = Arrays.stream(Indicator.values()).filter(i -> highest > 0
                && Math.abs(highest - contributions[i.ordinal()]) <= 1e-9 * highest).toList();
        return new SessionAssessmentStatistics(fullNanos > 0 ? OptionalDouble.of(weightedScore / fullNanos)
                : OptionalDouble.empty(), Double.isFinite(maximum) ? OptionalDouble.of(maximum) : OptionalDouble.empty(),
                millis, millis.getOrDefault(AssessmentLevel.INSUFFICIENT_DATA, 0L),
                previous == null ? 0 : previous.notifications(), directEarWarnings,
                coverageAvailable ? Math.min(span, fullNanos) / (double) span : Double.NaN,
                dominant, settings, settingsChanged);
    }
}
