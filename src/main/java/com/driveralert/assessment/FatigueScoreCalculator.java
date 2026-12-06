package com.driveralert.assessment;

import com.driveralert.model.AssessmentEvidence;
import com.driveralert.model.AssessmentEvidence.Availability;
import com.driveralert.model.AssessmentEvidence.Indicator;
import com.driveralert.model.AssessmentEvidence.Measurement;
import com.driveralert.model.AssessmentSettings;
import com.driveralert.model.MonitoringResult;
import java.util.List;
import java.util.concurrent.TimeUnit;

final class FatigueScoreCalculator {
    private FatigueScoreCalculator() {}

    static List<AssessmentEvidence> calculate(AssessmentSettings settings, MonitoringResult detection,
                                               EvidenceWindow window, boolean eye, boolean mouth, boolean pose,
                                               boolean activeExtended) {
        var stage5 = detection.fatigue();
        var ear = detection.settings();
        long closure = detection.eyeClosureMillis();
        long blinkLimit = ear.maximumBlinkMillis();
        double sustained = closure < ear.cautionMillis()
                ? .5 * (closure - blinkLimit) / (ear.cautionMillis() - blinkLimit)
                : .5 + .5 * (closure - ear.cautionMillis()) / (ear.warningMillis() - ear.cautionMillis());

        double eyeCoverage = window.coverage(window.eyes());
        double mouthCoverage = window.coverage(window.mouth());
        double poseCoverage = window.coverage(window.pose());
        boolean eyeReady = ready(settings, window.eyes(), eyeCoverage) && Double.isFinite(stage5.rollingClosurePercent());
        boolean mouthReady = ready(settings, window.mouth(), mouthCoverage) && Double.isFinite(stage5.yawnsPerMinute());
        boolean poseReady = ready(settings, window.pose(), poseCoverage);

        // The current long closure already contributes to sustained closure.
        long activeClosed = closure > blinkLimit ? TimeUnit.MILLISECONDS.toNanos(closure) : 0;
        double rolling = window.eyes() > 0
                ? 100.0 * Math.max(0, window.closed() - activeClosed) / window.eyes() : Double.NaN;
        double blinkRate = EvidenceWindow.rate(window.blinks(), window.eyes());
        double meanBlink = window.meanBlinkMillis();
        int extended = Math.max(0, window.extended() - (activeExtended ? 1 : 0));
        double prolongedBlink = Double.isFinite(meanBlink)
                ? unit((meanBlink - blinkLimit / 2.0) / (blinkLimit / 2.0)) * unit(blinkRate / 30) : 0;
        double yawnRate = EvidenceWindow.rate(window.yawns(), window.mouth());
        double nodRate = EvidenceWindow.rate(window.nods(), window.pose());

        return List.of(
                evidence(settings, Indicator.SUSTAINED_CLOSURE, eye, true, eyeCoverage, sustained,
                        new Measurement("Current closure", eye ? closure : Double.NaN, "ms"),
                        new Measurement("EAR warning threshold", ear.warningMillis(), "ms")),
                evidence(settings, Indicator.ROLLING_CLOSURE, eye, eyeReady, eyeCoverage, rolling / 40,
                        new Measurement("Closure in evidence window after overlap adjustment", rolling, "%"),
                        new Measurement("Stage 5 rolling eye closure", stage5.rollingClosurePercent(), "%")),
                evidence(settings, Indicator.YAWNING, mouth, mouthReady, mouthCoverage,
                        Math.min(window.yawns(), yawnRate) / 3,
                        new Measurement("Recent potential yawns", window.yawns(), ""),
                        new Measurement("Potential yawns per valid minute", yawnRate, "/min")),
                evidence(settings, Indicator.BLINK_BEHAVIOR, eye, eyeReady, eyeCoverage,
                        Math.max(extended / 3.0, prolongedBlink),
                        new Measurement("Recent extended closures after overlap adjustment", extended, ""),
                        new Measurement("Completed blinks per valid minute", blinkRate, "/min"),
                        new Measurement("Recent mean completed blink", meanBlink, "ms")),
                evidence(settings, Indicator.NODS, pose, poseReady, poseCoverage,
                        Math.min(window.nods(), nodRate) / 3,
                        new Measurement("Recent potential nods", window.nods(), ""),
                        new Measurement("Potential nods per valid minute", nodRate, "/min")));
    }

    private static boolean ready(AssessmentSettings settings, long valid, double coverage) {
        return valid >= TimeUnit.MILLISECONDS.toNanos(settings.minimumValidMillis())
                && coverage >= settings.minimumCoverage();
    }

    private static double unit(double value) {
        return Double.isFinite(value) ? Math.clamp(value, 0, 1) : 0;
    }

    private static AssessmentEvidence evidence(AssessmentSettings settings, Indicator indicator, boolean valid,
                                               boolean ready, double coverage, double normalized, Measurement... data) {
        double weight = settings.weights().forIndicator(indicator);
        Availability availability = weight == 0 ? Availability.DISABLED : !valid ? Availability.TRACKING_UNAVAILABLE
                : !ready ? Availability.INSUFFICIENT_COVERAGE : Availability.AVAILABLE;
        return new AssessmentEvidence(indicator, weight,
                availability == Availability.AVAILABLE ? weight * unit(normalized) : 0, availability,
                coverage, List.of(data));
    }
}
