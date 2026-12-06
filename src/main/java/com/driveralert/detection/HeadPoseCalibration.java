package com.driveralert.detection;

import com.driveralert.model.PoseAngles;
import com.driveralert.model.PoseCalibrationResult;
import com.driveralert.model.PoseCalibrationResult.State;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import java.util.function.ToDoubleFunction;

public final class HeadPoseCalibration {
    private static final long WINDOW = TimeUnit.SECONDS.toNanos(5);
    private static final long MIN_INTERVAL = TimeUnit.MILLISECONDS.toNanos(25);
    private static final double MAX_DEVIATION = 5;
    private static final int MIN_SAMPLES = 20;

    private record Sample(long time, PoseAngles angles, int segment) {}

    private final long started;
    private final Optional<PoseAngles> original;
    private final List<Sample> samples = new ArrayList<>();
    private PoseCalibrationResult result;
    private int segment;

    public HeadPoseCalibration(long started, Optional<PoseAngles> original) {
        this.started = started;
        this.original = original;
        result = PoseCalibrationResult.collecting(original);
    }

    public PoseCalibrationResult observe(PoseAngles angles, long now, long maximumGap) {
        if (result.state() != State.COLLECTING) {
            return result;
        }
        long elapsed = now - started;
        if (angles == null || !angles.finite()) {
            segment++;
        } else if (elapsed >= 0 && elapsed <= WINDOW
                && (samples.isEmpty() || now - samples.getLast().time() >= MIN_INTERVAL)) {
            samples.add(new Sample(now, angles, segment));
        }
        result = elapsed >= WINDOW ? finish(maximumGap)
                : new PoseCalibrationResult(State.COLLECTING, Math.clamp(elapsed / (double) WINDOW, 0, 1),
                        samples.size(), original);
        return result;
    }

    public PoseCalibrationResult cancel() {
        if (result.state() == State.COLLECTING) {
            result = new PoseCalibrationResult(State.CANCELED, result.fraction(), samples.size(), original);
        }
        return result;
    }

    private PoseCalibrationResult finish(long maximumGap) {
        if (samples.size() < MIN_SAMPLES) {
            return failed(samples.size());
        }
        PoseAngles center = median(samples);
        List<Sample> accepted = new ArrayList<>();
        Sample previous = null;
        long valid = 0;
        boolean unstable = false;
        for (Sample sample : samples) {
            if (within(sample.angles().relativeTo(center), MAX_DEVIATION)) {
                if (previous != null && previous.segment() == sample.segment()
                        && sample.time() - previous.time() <= maximumGap) {
                    valid += sample.time() - previous.time();
                }
                previous = sample;
                accepted.add(sample);
            } else {
                previous = null;
                unstable = true;
            }
        }
        if (accepted.size() < MIN_SAMPLES || valid < WINDOW * 3 / 5
                || unstable && accepted.size() * 4 < samples.size() * 3) {
            return failed(accepted.size());
        }
        return new PoseCalibrationResult(State.SUCCEEDED, 1, accepted.size(), Optional.of(median(accepted)));
    }

    private PoseCalibrationResult failed(int samples) {
        return new PoseCalibrationResult(State.FAILED, 1, samples, original);
    }

    private static boolean within(PoseAngles offset, double tolerance) {
        return Math.abs(offset.pitch()) <= tolerance && Math.abs(offset.yaw()) <= tolerance
                && Math.abs(offset.roll()) <= tolerance;
    }

    private static PoseAngles median(List<Sample> samples) {
        return new PoseAngles(median(samples, PoseAngles::pitch), median(samples, PoseAngles::yaw),
                median(samples, PoseAngles::roll));
    }

    private static double median(List<Sample> samples, ToDoubleFunction<PoseAngles> coordinate) {
        double reference = coordinate.applyAsDouble(samples.getFirst().angles());
        double[] values = samples.stream().mapToDouble(sample ->
                PoseAngles.wrap(coordinate.applyAsDouble(sample.angles()) - reference)).toArray();
        Arrays.sort(values);
        return PoseAngles.wrap(reference + (values[(values.length - 1) / 2] + values[values.length / 2]) / 2);
    }
}
