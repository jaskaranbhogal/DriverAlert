package com.driveralert.detection;

import com.driveralert.model.EyeMetrics;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.TimeUnit;

/** Bounded, worker-owned collection of naturally open eye observations. */
public final class CalibrationService {
    public enum State { IDLE, COLLECTING, SUCCEEDED, FAILED, CANCELED }
    public record Progress(State state, double fraction, int samples, double baseline, String message) {
        public static Progress idle() {
            return new Progress(State.IDLE, 0, 0, Double.NaN, "");
        }

        public static Progress collecting() {
            return new Progress(State.COLLECTING, 0, 0, Double.NaN,
                    "Face the camera and keep your eyes naturally open.");
        }

        public static Progress canceled() {
            return new Progress(State.CANCELED, 0, 0, Double.NaN, "Calibration canceled.");
        }
    }

    private record Sample(long time, double ear) {}

    private static final long WINDOW = TimeUnit.SECONDS.toNanos(5);
    private static final long MIN_INTERVAL = TimeUnit.MILLISECONDS.toNanos(25);
    private static final int MIN_SAMPLES = 20;
    private final List<Sample> observations = new ArrayList<>();
    private final long started;
    private final long maxGap;
    private Progress progress = Progress.collecting();

    public CalibrationService(long started, long maximumGapMillis) {
        this.started = started;
        maxGap = TimeUnit.MILLISECONDS.toNanos(maximumGapMillis);
    }

    public Progress observe(EyeMetrics eyes, long now) {
        if (progress.state() != State.COLLECTING) {
            return progress;
        }
        long elapsed = now - started;
        if (elapsed >= 0 && elapsed <= WINDOW && (observations.isEmpty()
                || now - observations.getLast().time() >= MIN_INTERVAL)) {
            observations.add(new Sample(now, candidate(eyes)));
        }
        if (elapsed >= WINDOW) {
            progress = finish();
        } else {
            int count = (int) observations.stream().filter(sample -> Double.isFinite(sample.ear())).count();
            progress = new Progress(State.COLLECTING, Math.max(0, elapsed / (double) WINDOW), count,
                    Double.NaN, progress.message());
        }
        return progress;
    }

    private Progress finish() {
        double[] candidates = observations.stream().mapToDouble(Sample::ear).filter(Double::isFinite).toArray();
        double center = median(candidates);
        double[] accepted = new double[candidates.length];
        long coverage = 0;
        Sample previous = null;
        int count = 0;
        for (Sample sample : observations) {
            if (sample.ear() >= center * 0.75 && sample.ear() <= center * 1.25) {
                accepted[count++] = sample.ear();
                if (previous != null && sample.time() - previous.time() <= maxGap) {
                    coverage += sample.time() - previous.time();
                }
                previous = sample;
            } else {
                previous = null;
            }
        }
        if (count < MIN_SAMPLES || coverage < WINDOW * 3 / 5) {
            return new Progress(State.FAILED, 1, count, Double.NaN,
                    "Too little reliable open-eye tracking. Face the camera, improve lighting, and retry.");
        }
        return new Progress(State.SUCCEEDED, 1, count, median(Arrays.copyOf(accepted, count)),
                "Calibration successful. Personalized thresholds are active.");
    }

    private static double candidate(EyeMetrics eyes) {
        double ear = eyes.averageEAR();
        return eyes.trackingValid() && ear >= 0.10 && ear <= 0.80
                && Math.min(eyes.leftEAR(), eyes.rightEAR()) >= 0.55 * Math.max(eyes.leftEAR(), eyes.rightEAR())
                ? ear : Double.NaN;
    }

    private static double median(double[] values) {
        if (values.length == 0) {
            return Double.NaN;
        }
        Arrays.sort(values);
        return (values[(values.length - 1) / 2] + values[values.length / 2]) / 2;
    }
}
