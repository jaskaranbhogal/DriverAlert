package com.driveralert.model;

import com.driveralert.model.AssessmentEvidence.Indicator;
import java.util.Objects;

public record AssessmentSettings(Weights weights, long windowMillis, long minimumValidMillis, double minimumCoverage,
                                 double elevatedThreshold, double highThreshold, double criticalThreshold,
                                 double recoveryMargin, long escalationMillis, long recoveryMillis,
                                 long notificationCooldownMillis, boolean notifyHigh, boolean combinedAudio) {
    public record Weights(double sustained, double rolling, double yawns, double blinks, double nods) {
        public Weights {
            if (!weight(sustained) || !weight(rolling) || !weight(yawns) || !weight(blinks) || !weight(nods)
                    || Math.abs(sustained + rolling + yawns + blinks + nods - 100) > 1e-9) {
                throw new IllegalArgumentException("Indicator weights must be nonnegative and total 100.");
            }
        }

        private static boolean weight(double value) {
            return Double.isFinite(value) && value >= 0 && value <= 100;
        }

        public double forIndicator(Indicator indicator) {
            return switch (indicator) {
                case SUSTAINED_CLOSURE -> sustained;
                case ROLLING_CLOSURE -> rolling;
                case YAWNING -> yawns;
                case BLINK_BEHAVIOR -> blinks;
                case NODS -> nods;
            };
        }
    }

    public AssessmentSettings {
        Objects.requireNonNull(weights);
        if (windowMillis < 1 || windowMillis > 300_000 || minimumValidMillis < 1
                || minimumValidMillis > windowMillis || !Double.isFinite(minimumCoverage)
                || minimumCoverage <= 0 || minimumCoverage > 1) {
            throw new IllegalArgumentException("Use a window up to 300 seconds, valid time within that window, and coverage above 0% up to 100%.");
        }
        if (!Double.isFinite(elevatedThreshold) || !Double.isFinite(highThreshold) || !Double.isFinite(criticalThreshold)
                || elevatedThreshold <= 0 || highThreshold <= elevatedThreshold || criticalThreshold <= highThreshold
                || criticalThreshold > 100 || !Double.isFinite(recoveryMargin)
                || recoveryMargin < 0 || recoveryMargin >= elevatedThreshold) {
            throw new IllegalArgumentException("Use increasing score thresholds above 0 and up to 100, with recovery margin below the first threshold.");
        }
        if (escalationMillis < 0 || escalationMillis > 60_000 || recoveryMillis < escalationMillis
                || recoveryMillis > 120_000 || notificationCooldownMillis < 0 || notificationCooldownMillis > 300_000) {
            throw new IllegalArgumentException("Use escalation up to 60 seconds, recovery at least as long up to 120 seconds, and cooldown up to 300 seconds.");
        }
    }

    public static AssessmentSettings defaults() {
        return new AssessmentSettings(new Weights(35, 30, 15, 10, 10), 60_000, 10_000, .70,
                25, 50, 75, 5, 1_000, 3_000, 30_000, true, false);
    }

    public AssessmentLevel band(double score) {
        if (score >= criticalThreshold) return AssessmentLevel.CRITICAL;
        if (score >= highThreshold) return AssessmentLevel.HIGH;
        if (score >= elevatedThreshold) return AssessmentLevel.ELEVATED;
        return AssessmentLevel.LOW;
    }
}
