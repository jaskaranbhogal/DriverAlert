package com.driveralert.detection;

import com.driveralert.model.DistractionSettings;
import com.driveralert.model.GazeReading;
import com.driveralert.model.GazeReading.Calibration;
import com.driveralert.model.GazeReading.CalibrationState;
import com.driveralert.model.GazeReading.Direction;
import com.driveralert.model.Point2D;
import com.driveralert.model.PoseAngles;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.ToDoubleFunction;

public final class GazeTracker {
    public enum Action { NONE, START, CANCEL, RESET }
    private final List<Point2D> samples = new ArrayList<>();
    private Calibration calibration = Calibration.defaults();
    private long start;
    private long sampledAt;
    private long calibrationValid;
    private long previousTime;
    private long orderedTime;
    private boolean seen;
    private Point2D smoothed;
    private Direction previous = Direction.UNAVAILABLE;

    public boolean useNeutral(Point2D neutral) {
        Double x = neutral == null ? null : neutral.x();
        Double y = neutral == null ? null : neutral.y();
        if (java.util.Objects.equals(x, calibration.neutralX()) && java.util.Objects.equals(y, calibration.neutralY())) {
            return false;
        }
        calibration = neutral == null ? Calibration.defaults() : new Calibration(CalibrationState.CALIBRATED, x, y, 1);
        smoothed = null;
        previous = Direction.UNAVAILABLE;
        return true;
    }

    public GazeReading observe(Action action, Point2D iris, PoseAngles pose, double quality, long timestamp,
                               long maximumGap, DistractionSettings settings) {
        if (action != Action.NONE) {
            smoothed = null;
            previous = Direction.UNAVAILABLE;
        }
        switch (action) {
            case START -> {
                start = timestamp;
                samples.clear();
                calibrationValid = 0;
                calibration = baseline(CalibrationState.COLLECTING, 0);
            }
            case CANCEL -> {
                if (calibration.state() == CalibrationState.COLLECTING) calibration = baseline(CalibrationState.CANCELED, 0);
            }
            case RESET -> calibration = Calibration.defaults();
            default -> {}
        }
        boolean ordered = !seen || timestamp - orderedTime > 0;
        if (ordered) orderedTime = timestamp;
        seen = true;
        long gap = timestamp - previousTime;
        if (!ordered || iris == null || !Double.isFinite(iris.x()) || !Double.isFinite(iris.y())) {
            iris = null;
        }
        if (iris == null || gap > maximumGap) {
            smoothed = null;
            previous = Direction.UNAVAILABLE;
        }
        boolean compensated = pose != null && Math.abs(pose.yaw()) <= 30 && Math.abs(pose.pitch()) <= 25;
        Point2D corrected = iris == null ? null : compensated
                ? new Point2D(iris.x() + pose.yaw() * .002, iris.y() - pose.pitch() * .001) : iris;
        if (calibration.state() == CalibrationState.COLLECTING) {
            double progress = Math.clamp((timestamp - start) / 2_000_000_000.0, 0, 1);
            if (corrected != null && smoothed != null && gap > 0 && gap <= maximumGap) calibrationValid += gap;
            if (corrected != null && (samples.isEmpty() || timestamp - sampledAt >= 40_000_000)) {
                samples.add(corrected);
                sampledAt = timestamp;
            }
            calibration = baseline(CalibrationState.COLLECTING, progress);
            smoothed = corrected;
            previousTime = timestamp;
            if (progress == 1) {
                finishCalibration();
                smoothed = null;
            }
            return GazeReading.unavailable(calibration);
        }
        previousTime = timestamp;
        if (corrected == null) return GazeReading.unavailable(calibration);
        double alpha = smoothed == null ? 1 : -Math.expm1(-gap / 100_000_000.0);
        smoothed = smoothed == null ? corrected : new Point2D(smoothed.x() + alpha * (corrected.x() - smoothed.x()),
                smoothed.y() + alpha * (corrected.y() - smoothed.y()));
        double x = smoothed.x() - (calibration.neutralX() == null ? 0 : calibration.neutralX());
        double y = smoothed.y() - (calibration.neutralY() == null ? 0 : calibration.neutralY());
        double horizontal = x / settings.horizontalThreshold();
        double vertical = y / settings.verticalThreshold();
        previous = classify(horizontal, vertical);
        return new GazeReading(previous, x, y, quality, compensated, calibration);
    }

    private Direction classify(double horizontal, double vertical) {
        if (previous == Direction.LEFT && horizontal > .70 || previous == Direction.RIGHT && horizontal < -.70
                || previous == Direction.UP && vertical < -.70 || previous == Direction.DOWN && vertical > .70) return previous;
        if (Math.abs(horizontal) < 1 && Math.abs(vertical) < 1) return Direction.FORWARD;
        // Unmirrored preview: image-right is the subject’s left.
        if (Math.abs(horizontal) >= Math.abs(vertical)) return horizontal > 0 ? Direction.LEFT : Direction.RIGHT;
        return vertical > 0 ? Direction.DOWN : Direction.UP;
    }

    private Calibration baseline(CalibrationState state, double progress) {
        return new Calibration(state, calibration.neutralX(), calibration.neutralY(), progress);
    }

    private void finishCalibration() {
        if (samples.size() < 10 || calibrationValid < 1_200_000_000L) {
            calibration = baseline(CalibrationState.FAILED, 1);
            return;
        }
        double x = median(Point2D::x);
        double y = median(Point2D::y);
        long stable = samples.stream().filter(p -> Math.hypot(p.x() - x, p.y() - y) <= .07).count();
        calibration = stable >= .8 * samples.size() ? new Calibration(CalibrationState.CALIBRATED, x, y, 1)
                : baseline(CalibrationState.FAILED, 1);
    }

    private double median(ToDoubleFunction<Point2D> function) {
        return samples.stream().mapToDouble(function).boxed().sorted(Comparator.naturalOrder())
                .skip(samples.size() / 2).findFirst().orElseThrow();
    }
}
