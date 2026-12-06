package com.driveralert.model;

import java.util.Objects;

/** In-memory threshold selection. Sensitivity scales both thresholds by the same percentage. */
public record DetectionProfile(Mode mode, MonitoringSettings base, int sensitivityPercent, double baselineEar) {
    public enum Mode { DEFAULT, CALIBRATED, MANUAL }

    public DetectionProfile {
        Objects.requireNonNull(mode);
        Objects.requireNonNull(base);
        if (sensitivityPercent < -25 || sensitivityPercent > 25) {
            throw new IllegalArgumentException("Sensitivity must be between −25% and +25%.");
        }
        double factor = scale(sensitivityPercent);
        double close = base.closureThreshold() * factor;
        double reopen = base.reopeningThreshold() * factor;
        if (close <= 0 || close >= reopen || base.reopeningThreshold() > 1 || reopen > 1) {
            throw new IllegalArgumentException("Base and effective EAR thresholds must be positive, ordered, and at most 1.0.");
        }
        if (mode == Mode.CALIBRATED) {
            if (!Double.isFinite(baselineEar) || baselineEar <= 0) {
                throw new IllegalArgumentException("Calibration baseline must be positive and finite.");
            }
        } else {
            baselineEar = Double.NaN;
        }
    }

    public static DetectionProfile defaults() {
        return new DetectionProfile(Mode.DEFAULT, MonitoringSettings.defaults(), 0, Double.NaN);
    }

    public MonitoringSettings effective() {
        return settings(base.closureThreshold() * scale(sensitivityPercent),
                base.reopeningThreshold() * scale(sensitivityPercent), base.cautionMillis(), base.warningMillis());
    }

    public DetectionProfile calibrated(double baseline) {
        return new DetectionProfile(Mode.CALIBRATED,
                settings(baseline * 0.70, baseline * 0.80, base.cautionMillis(), base.warningMillis()),
                sensitivityPercent, baseline);
    }

    public DetectionProfile edited(Mode selectedMode, double close, double reopen,
                                   int sensitivity, long caution, long warning) {
        var defaults = MonitoringSettings.defaults();
        return switch (selectedMode) {
            case DEFAULT -> new DetectionProfile(selectedMode,
                    settings(defaults.closureThreshold(), defaults.reopeningThreshold(), caution, warning),
                    sensitivity, Double.NaN);
            case CALIBRATED -> {
                if (mode != Mode.CALIBRATED) {
                    throw new IllegalArgumentException("Calibrate first to select automatic thresholds.");
                }
                yield new DetectionProfile(selectedMode,
                        settings(base.closureThreshold(), base.reopeningThreshold(), caution, warning),
                        sensitivity, baselineEar);
            }
            case MANUAL -> new DetectionProfile(selectedMode, settings(close, reopen, caution, warning),
                    sensitivity, Double.NaN);
        };
    }

    private MonitoringSettings settings(double close, double reopen, long caution, long warning) {
        return new MonitoringSettings(close, reopen, base.minimumBlinkMillis(), base.maximumBlinkMillis(),
                caution, warning, base.maximumObservationGapMillis());
    }

    private static double scale(int sensitivity) {
        return 1 + sensitivity / 100.0;
    }
}
