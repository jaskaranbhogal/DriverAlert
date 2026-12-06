package com.driveralert.evaluation;

import java.util.List;

public record EvaluationMetrics(int truePositives, int falsePositives, int falseNegatives, int observedEvents,
                                int annotatedEvents, Double precision, Double recall, Double f1,
                                Double meanTimingOffsetMillis, Double meanOnsetLatencyMillis,
                                List<Long> timingOffsetsMillis, List<Long> onsetLatenciesMillis) {
    public static EvaluationMetrics calculate(EventMatcher.Result matched) {
        int tp = matched.matches().size();
        int fp = matched.falsePositives().size();
        int fn = matched.missed().size();
        var offsets = matched.matches().stream().map(EventMatcher.Match::offsetMillis).toList();
        var latencies = matched.matches().stream().map(EventMatcher.Match::onsetLatencyMillis)
                .filter(java.util.Objects::nonNull).toList();
        return new EvaluationMetrics(tp, fp, fn, tp + fp, tp + fn, ratio(tp, tp + fp), ratio(tp, tp + fn),
                ratio(2L * tp, 2L * tp + fp + fn), average(offsets), average(latencies), offsets, latencies);
    }

    private static Double ratio(long value, long denominator) {
        return denominator == 0 ? null : (double) value / denominator;
    }

    private static Double average(List<Long> values) {
        return values.isEmpty() ? null : values.stream().mapToLong(Long::longValue).average().orElseThrow();
    }
}
