package com.driveralert.evaluation;

import com.driveralert.detection.YawnDetector;
import com.driveralert.model.FatigueSettings;
import com.driveralert.model.MouthMetrics.Status;
import java.util.Locale;
import java.util.Set;

/** A deterministic timing test with labeled ratio traces and no image/model assumptions. */
final class MouthTraceEvaluation {
    private static final long[] STEPS = {27, 49, 34, 31, 46, 22};
    private static final Set<String> REFERENCE = Set.of("short simulated yawn", "long simulated yawn",
            "simulated yawn with dropout");

    private MouthTraceEvaluation() {}

    static void command() {
        System.out.println("Duration (ms)\tTP\tFP\tFN\tPrecision\tRecall\tSpeech FP\tMouth accuracy");
        for (long minimum : new long[] {1500, 1000, 750}) {
            var detector = new YawnDetector(new FatigueSettings(.45, .35, minimum, 60_000, 10_000, .70), 250);
            int count = 0;
            int correct = 0;
            int total = 0;
            int tp = 0;
            int fp = 0;
            int speech = 0;
            long time = 0;
            int frame = 0;
            for (var trace : new String[] {"smiling", "speech", "brief opening", "sustained wide opening",
                    "short simulated yawn", "long simulated yawn", "simulated yawn with dropout"}) {
                long onset = time + 200;
                long duration = duration(trace);
                for (; time < onset + duration + 300; time += STEPS[frame++ % STEPS.length]) {
                    long offset = time - onset;
                    boolean open = offset >= 0 && offset < duration && !trace.equals("smiling");
                    double mar = open ? opening(trace, offset) : .12;
                    var mouth = detector.observe(mar, time * 1_000_000, true);
                    if (Double.isFinite(mar)) {
                        total++;
                        if (mouth.status() != Status.UNAVAILABLE && open == (mouth.status() != Status.NORMAL)) correct++;
                    }
                    if (mouth.potentialYawns() > count) {
                        count++;
                        if (REFERENCE.contains(trace)) tp++;
                        else {
                            fp++;
                            if (trace.equals("speech")) speech++;
                        }
                    }
                }
            }
            System.out.printf(Locale.ROOT, "%d\t%d\t%d\t%d\t%.3f\t%.3f\t%d\t%.3f%n",
                    minimum, tp, fp, REFERENCE.size() - tp, tp / (double) (tp + fp), tp / (double) REFERENCE.size(),
                    speech, correct / (double) total);
        }
    }

    private static long duration(String trace) {
        return switch (trace) {
            case "speech" -> 2200;
            case "brief opening" -> 200;
            case "sustained wide opening" -> 800;
            case "short simulated yawn" -> 1200;
            case "long simulated yawn", "simulated yawn with dropout" -> 1800;
            default -> 1400;
        };
    }

    private static double opening(String trace, long offset) {
        if (trace.equals("speech")) return offset % 210 < 70 ? .55 : .40;
        if (trace.equals("simulated yawn with dropout") && offset >= 700 && offset < 777) return Double.NaN;
        return offset < 100 ? .46 : .66;
    }
}
