package com.driveralert.calibration;

import com.driveralert.calibration.CalibrationProfile.Step;
import com.driveralert.detection.CalibrationService;
import com.driveralert.detection.GazeTracker;
import com.driveralert.detection.HeadPoseCalibration;
import com.driveralert.detection.MouthCalibration;
import com.driveralert.detection.PoseSmoother;
import com.driveralert.model.DistractionSettings;
import com.driveralert.model.EyeMetrics;
import com.driveralert.model.GazeReading.CalibrationState;
import com.driveralert.model.HeadPoseEstimate;
import com.driveralert.model.HeadPoseSettings;
import com.driveralert.model.Point2D;
import com.driveralert.model.PoseAngles;
import com.driveralert.model.PoseCalibrationResult;
import com.driveralert.model.VisionSettings.Provider;
import java.time.Instant;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.TimeUnit;

/** One calibration workflow. Commands and observations are serialized by MonitoringService. */
public final class CalibrationWizard {
    public enum State { READY, CAPTURING, SUCCEEDED, FAILED, UNSUPPORTED, COMPLETE, CANCELED }
    public enum Outcome { CALIBRATED, SKIPPED, UNAVAILABLE }

    public record Status(Step step, State state, String instruction, double progress, boolean tracking,
                         int position, int total, Map<Step, Outcome> outcomes) {
        public boolean active() { return state != State.COMPLETE && state != State.CANCELED; }
    }

    private final List<Step> steps;
    private final Provider provider;
    private final EnumMap<Step, Outcome> outcomes = new EnumMap<>(Step.class);
    private final PoseSmoother gazePose = new PoseSmoother();
    private int index;
    private State state;
    private String instruction;
    private double progress;
    private boolean tracking;
    private boolean newCapture;
    private long started;
    private int eyeSamples;
    private CalibrationService eyes;
    private MouthCalibration mouth;
    private HeadPoseCalibration pose;
    private GazeTracker gaze;

    public CalibrationWizard(Provider provider, Step individual) {
        this.provider = provider;
        steps = individual == null ? List.of(Step.values()) : List.of(individual);
        prepare();
    }

    public Status status() {
        return new Status(index < steps.size() ? steps.get(index) : null, state, instruction, progress, tracking,
                Math.min(index + 1, steps.size()), steps.size(), Map.copyOf(outcomes));
    }

    public boolean active() { return state != State.COMPLETE && state != State.CANCELED; }

    public int eyeSamples() { return eyeSamples; }

    public void capture() {
        if (state == State.FAILED) prepare();
        if (state != State.READY) return;
        state = State.CAPTURING;
        newCapture = true;
        progress = mouth == null ? 0 : mouth.stage().ordinal() / 3.0;
        if (mouth != null) instruction = mouth.stage().instruction() + " while the sample is captured.";
    }

    public void next() {
        if (state == State.SUCCEEDED || state == State.UNSUPPORTED) advance();
    }

    public void skip() {
        if (!active()) return;
        if (state != State.SUCCEEDED) {
            outcomes.put(steps.get(index), state == State.UNSUPPORTED ? Outcome.UNAVAILABLE : Outcome.SKIPPED);
        }
        advance();
    }

    public void cancel() {
        if (!active()) return;
        state = State.CANCELED;
        instruction = "Calibration canceled.";
        clearCollectors();
    }

    private void advance() {
        index++;
        prepare();
    }

    private void prepare() {
        clearCollectors();
        progress = 0;
        tracking = false;
        if (index == steps.size()) {
            state = State.COMPLETE;
            instruction = "Calibration complete.";
            return;
        }
        var step = steps.get(index);
        if (step == Step.GAZE && provider != Provider.MODERN) {
            state = State.UNSUPPORTED;
            outcomes.put(step, Outcome.UNAVAILABLE);
            instruction = "Forward gaze needs the modern Face Mesh provider.";
            return;
        }
        state = State.READY;
        if (step == Step.MOUTH) {
            mouth = new MouthCalibration();
            instruction = mouth.stage().instruction() + ", then select Capture.";
        } else {
            instruction = step.instruction();
        }
    }

    private void clearCollectors() {
        eyes = null;
        mouth = null;
        pose = null;
        gaze = null;
        gazePose.reset();
    }

    /** Returns the original profile unless an existing collector accepts a new baseline. */
    public CalibrationProfile observe(CalibrationProfile profile, EyeMetrics eyeReading, double mar,
                                      HeadPoseEstimate estimate, Point2D iris, double quality, long time,
                                      boolean reliable, boolean subjectChanged, long maximumGapMillis,
                                      HeadPoseSettings headSettings, DistractionSettings distractionSettings) {
        if (state != State.READY && state != State.CAPTURING) return profile;
        var step = steps.get(index);
        PoseAngles angles = reliable && estimate != null && estimate.angles().finite()
                && estimate.normalizedError() >= 0 && estimate.normalizedError() <= headSettings.maximumReprojectionError()
                ? estimate.angles() : null;
        tracking = reliable && switch (step) {
            case EYES -> eyeReading.trackingValid();
            case MOUTH -> Double.isFinite(mar);
            case POSE -> angles != null;
            case GAZE -> iris != null;
        };
        if (subjectChanged && (state == State.CAPTURING
                || mouth != null && mouth.stage() != MouthCalibration.Stage.REST)) {
            fail("Face tracking changed during capture. Hold still with one face in view, then retry.");
        }
        if (state != State.CAPTURING) return profile;
        boolean first = newCapture;
        if (first) {
            started = time;
            newCapture = false;
        }
        long gap = TimeUnit.MILLISECONDS.toNanos(maximumGapMillis);
        return switch (step) {
            case EYES -> {
                if (first) eyes = new CalibrationService(time, maximumGapMillis);
                var result = eyes.observe(tracking ? eyeReading : EyeMetrics.unavailable(time), time);
                progress = result.fraction();
                eyeSamples = result.samples();
                if (result.state() == CalibrationService.State.FAILED) fail(result.message());
                if (result.state() != CalibrationService.State.SUCCEEDED) yield profile;
                succeed(step);
                yield profile.withEyes(new CalibrationProfile.Eye(result.baseline(), timestamp()));
            }
            case MOUTH -> {
                if (first) mouth.capture();
                var before = mouth.stage();
                mouth.observe(tracking ? mar : Double.NaN, time);
                progress = Math.min(1, (before.ordinal() + mouth.progress()) / 3);
                if (mouth.complete()) {
                    var result = mouth.result();
                    if (result.isEmpty()) {
                        fail("The captures overlap. Retry with three distinct openings.");
                        yield profile;
                    }
                    succeed(step);
                    yield profile.withMouth(new CalibrationProfile.Mouth(result.get(), timestamp()));
                }
                if (!mouth.collecting()) {
                    state = State.READY;
                    instruction = mouth.stage().instruction() + ", then select Capture.";
                } else if (time - started >= TimeUnit.SECONDS.toNanos(8)) {
                    fail("Too little continuous mouth tracking. Improve lighting and retry.");
                }
                yield profile;
            }
            case POSE -> {
                if (first) pose = new HeadPoseCalibration(time, Optional.empty());
                var result = pose.observe(angles, time, gap);
                progress = result.fraction();
                if (result.state() == PoseCalibrationResult.State.FAILED) {
                    fail("Too little stable pose tracking. Face forward in even light and retry.");
                }
                if (result.state() != PoseCalibrationResult.State.SUCCEEDED) yield profile;
                succeed(step);
                yield profile.withPose(new CalibrationProfile.Pose(result.neutral().orElseThrow(), timestamp()));
            }
            case GAZE -> {
                if (first) gaze = new GazeTracker();
                var smoothed = gazePose.observe(angles, time, headSettings.smoothingMillis(), gap);
                var relative = smoothed == null || profile.pose() == null ? smoothed
                        : smoothed.inNeutralFrame(profile.pose().neutral());
                var result = gaze.observe(first ? GazeTracker.Action.START : GazeTracker.Action.NONE,
                        tracking ? iris : null, relative, quality, time, gap, distractionSettings).calibration();
                progress = result.progress();
                if (result.state() == CalibrationState.FAILED) {
                    fail("Too little stable iris tracking. Look forward in even light and retry.");
                }
                if (result.state() != CalibrationState.CALIBRATED) yield profile;
                succeed(step);
                yield profile.withGaze(new CalibrationProfile.Gaze(new Point2D(result.neutralX(), result.neutralY()), timestamp()));
            }
        };
    }

    private void succeed(Step step) {
        state = State.SUCCEEDED;
        outcomes.put(step, Outcome.CALIBRATED);
        progress = 1;
        instruction = "Calibration accepted.";
        clearCollectors();
    }

    private void fail(String message) {
        state = State.FAILED;
        instruction = message;
        clearCollectors();
    }

    private static String timestamp() { return Instant.now().toString(); }
}
