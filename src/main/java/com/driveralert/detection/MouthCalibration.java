package com.driveralert.detection;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** Collects three distinct poses. Time between missing samples never accrues toward a capture. */
public final class MouthCalibration {
    public enum Stage {
        REST("Relax with your lips closed"),
        OPEN("Hold a comfortable opening"),
        WIDE("Hold a comfortably wide opening");

        private final String instruction;
        Stage(String instruction) { this.instruction = instruction; }
        public String instruction() { return instruction; }
    }

    public record Thresholds(double close, double open, double wide) {}

    private static final long CAPTURE_NANOS = 750_000_000;
    private static final long MAX_GAP = 160_000_000;
    private final List<List<Double>> samples = List.of(new ArrayList<>(), new ArrayList<>(), new ArrayList<>());
    private Stage stage = Stage.REST;
    private boolean collecting;
    private boolean complete;
    private long last;
    private long duration;

    public Stage stage() { return stage; }
    public boolean collecting() { return collecting; }
    public boolean complete() { return complete; }
    public double progress() { return Math.min(1, duration / (double) CAPTURE_NANOS); }

    public void capture() {
        if (complete || collecting) return;
        duration = 0;
        collecting = true;
    }

    public void observe(double reading, long time) {
        if (!collecting) return;
        var values = samples.get(stage.ordinal());
        long gap = time - last;
        if (!Double.isFinite(reading) || reading < 0 || reading > 2 || !values.isEmpty() && (gap <= 0 || gap > MAX_GAP)) {
            values.clear();
            duration = 0;
        }
        if (!Double.isFinite(reading) || reading < 0 || reading > 2) return;
        if (!values.isEmpty()) duration += gap;
        values.add(reading);
        last = time;
        if (duration >= CAPTURE_NANOS && values.size() >= 8) {
            collecting = false;
            if (stage == Stage.WIDE) complete = true;
            else stage = Stage.values()[stage.ordinal() + 1];
        }
    }

    public Optional<Thresholds> result() {
        if (!complete) return Optional.empty();
        double restHigh = quantile(samples.get(0), .85);
        double openLow = quantile(samples.get(1), .15);
        double openHigh = quantile(samples.get(1), .85);
        double wideLow = quantile(samples.get(2), .15);
        if (openLow - restHigh < .035 || wideLow - openHigh < .045) return Optional.empty();
        return Optional.of(new Thresholds(restHigh + .30 * (openLow - restHigh),
                restHigh + .65 * (openLow - restHigh), (openHigh + wideLow) / 2));
    }

    private static double quantile(List<Double> samples, double fraction) {
        var ordered = samples.stream().mapToDouble(Double::doubleValue).sorted().toArray();
        return ordered[(int) Math.round((ordered.length - 1) * fraction)];
    }
}
