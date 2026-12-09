package com.driveralert.service;

import com.driveralert.analytics.SessionRecord;
import com.driveralert.analytics.SessionTimeline;
import com.driveralert.assessment.FatigueAssessmentEngine;
import com.driveralert.capture.FrameSource.FrameTime;
import com.driveralert.capture.InputSource;
import com.driveralert.calibration.CalibrationProfile;
import com.driveralert.calibration.CalibrationProfile.Step;
import com.driveralert.detection.CalibrationService.Progress;
import com.driveralert.detection.GazeTracker;
import com.driveralert.detection.DistractionTracker;
import com.driveralert.model.AssessmentSettings;
import com.driveralert.model.DistractionReading;
import com.driveralert.model.DistractionSettings;
import com.driveralert.model.EyeMetrics;
import com.driveralert.model.FatigueAssessment;
import com.driveralert.model.FatigueSettings;
import com.driveralert.model.HeadPoseEstimate;
import com.driveralert.model.HeadPoseMetrics;
import com.driveralert.model.PoseCalibrationResult;
import java.util.concurrent.TimeUnit;

/** Shared analysis boundary after image measurements and before preview publication. */
final class ObservationPipeline {
    record Reading(SessionAnalysis.Reading eyes, HeadPoseMetrics pose, FatigueAssessment assessment,
                   long assessmentNanos, DistractionReading distraction) {}

    private final SessionAnalysis eyes;
    private final SessionStatistics statistics;
    private final PoseAnalysis pose = new PoseAnalysis();
    private final FatigueAssessmentEngine assessment;
    private final SessionTimeline timeline;
    private final DistractionTracker distraction = new DistractionTracker();
    private boolean wasPaused;

    ObservationPipeline(InputSource.Type source, long started, SessionRecord.Configuration initial) {
        eyes = new SessionAnalysis(initial.eyes(), initial.fatigue());
        statistics = new SessionStatistics(source, started, initial.eyes());
        assessment = new FatigueAssessmentEngine(initial.assessment());
        timeline = new SessionTimeline(source, started, initial);
    }

    Reading observe(SessionAnalysis.Control control, PoseAnalysis.Control poseControl,
                    AssessmentSettings settings, long revision, boolean wasCalibratingPose,
                    EyeMetrics metrics, double mar, HeadPoseEstimate estimate, FrameTime time,
                    double fps, long published, boolean measure) {
        return observe(control, poseControl, settings, revision, wasCalibratingPose, metrics, mar, estimate, time,
                fps, published, measure, null, DistractionSettings.defaults());
    }

    Reading observe(SessionAnalysis.Control control, PoseAnalysis.Control poseControl,
                    AssessmentSettings settings, long revision, boolean wasCalibratingPose,
                    EyeMetrics metrics, double mar, HeadPoseEstimate estimate, FrameTime time,
                    double fps, long published, boolean measure, DistractionTracker.Input vision,
                    DistractionSettings distractionSettings) {
        return observe(control, poseControl, settings, revision, wasCalibratingPose, metrics, mar, estimate, time,
                fps, published, measure, vision, distractionSettings, control.fatigue(), false);
    }

    Reading observe(SessionAnalysis.Control control, PoseAnalysis.Control poseControl,
                    AssessmentSettings settings, long revision, boolean wasCalibratingPose,
                    EyeMetrics metrics, double mar, HeadPoseEstimate estimate, FrameTime time,
                    double fps, long published, boolean measure, DistractionTracker.Input vision,
                    DistractionSettings distractionSettings, FatigueSettings mouthSettings, boolean breakMouth) {
        return observe(control, poseControl, settings, revision, wasCalibratingPose, metrics, mar, estimate, time,
                fps, published, measure, vision, distractionSettings, mouthSettings, breakMouth, null, false, null, null);
    }

    Reading observe(SessionAnalysis.Control control, PoseAnalysis.Control poseControl,
                    AssessmentSettings settings, long revision, boolean wasCalibratingPose,
                    EyeMetrics metrics, double mar, HeadPoseEstimate estimate, FrameTime time,
                    double fps, long published, boolean measure, DistractionTracker.Input vision,
                    DistractionSettings distractionSettings, FatigueSettings mouthSettings, boolean breakMouth,
                    CalibrationProfile profile, boolean paused, Step accepted, Progress eyeProgress) {
        if (paused) {
            metrics = EyeMetrics.unavailable(metrics.timestampNanos());
            mar = Double.NaN;
            estimate = null;
            if (vision != null) {
                vision = new DistractionTracker.Input(null, null, false, false, GazeTracker.Action.NONE, vision.vision());
            }
        }
        if (profile != null) {
            pose.useNeutral(profile.pose() == null ? null : profile.pose().neutral());
            distraction.useNeutral(profile.gaze() == null ? null : profile.gaze().neutral());
        }
        boolean reliable = time.reliable() && !paused;
        breakMouth |= paused && !wasPaused;
        wasPaused = paused;
        var reading = eyes.observe(control, metrics, mar, reliable, fps, time.receivedNanos(),
                mouthSettings, breakMouth, paused);
        statistics.observe(metrics, reading.detection(), published, reading.profile(), time.reliable());
        statistics.observeFatigue(reading.fatigue());
        long gap = TimeUnit.MILLISECONDS.toNanos(reading.detection().settings().maximumObservationGapMillis());
        var head = pose.observe(poseControl, estimate, reliable, time.observationNanos(), time.receivedNanos(), gap);
        boolean poseCalibrationFrame = wasCalibratingPose && head.relative().isEmpty();
        var observation = new FatigueAssessmentEngine.Observation(reading.detection(), head, reliable,
                reading.fatigue().validEyeNanos(), reading.fatigue().closedEyeNanos(), reading.fatigue().validMouthNanos(),
                poseCalibrationFrame);
        long start = measure ? System.nanoTime() : 0;
        var result = assessment.observe(observation, settings, revision);
        long assessmentNanos = measure ? System.nanoTime() - start : 0;
        var attention = vision == null ? null : distraction.observe(vision, head, time.observationNanos(),
                reliable, gap, distractionSettings);
        timeline.observe(metrics, reading.detection(), eyeProgress == null ? reading.calibration() : eyeProgress, head, result,
                new SessionRecord.Configuration(reading.profile(), mouthSettings, head.settings(),
                        result.settings(), head.calibration().neutral().orElse(null)), attention, profile != null, accepted);
        return new Reading(reading, head, result, assessmentNanos, attention);
    }

    boolean paused() { return wasPaused; }

    SessionRecord finish(long ended, SessionRecord.Completion completion) {
        var summary = statistics.finish(ended, pose, assessment);
        return timeline.finish(summary, completion, distraction.finish(summary.mediaMillis().orElse(summary.wallMillis())));
    }
}
