package com.driveralert.service;

import com.driveralert.analytics.SessionRecord;
import com.driveralert.analytics.SessionTimeline;
import com.driveralert.assessment.FatigueAssessmentEngine;
import com.driveralert.capture.FrameSource.FrameTime;
import com.driveralert.capture.InputSource;
import com.driveralert.model.AssessmentSettings;
import com.driveralert.model.EyeMetrics;
import com.driveralert.model.FatigueAssessment;
import com.driveralert.model.HeadPoseEstimate;
import com.driveralert.model.HeadPoseMetrics;
import com.driveralert.model.PoseCalibrationResult;
import java.util.concurrent.TimeUnit;

/** Shared analysis boundary after image measurements and before preview publication. */
final class ObservationPipeline {
    record Reading(SessionAnalysis.Reading eyes, HeadPoseMetrics pose, FatigueAssessment assessment,
                   long assessmentNanos) {}

    private final SessionAnalysis eyes;
    private final SessionStatistics statistics;
    private final PoseAnalysis pose = new PoseAnalysis();
    private final FatigueAssessmentEngine assessment;
    private final SessionTimeline timeline;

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
        var reading = eyes.observe(control, metrics, mar, time.reliable(), fps, time.receivedNanos());
        statistics.observe(metrics, reading.detection(), published, reading.profile(), time.reliable());
        statistics.observeFatigue(reading.fatigue());
        long gap = TimeUnit.MILLISECONDS.toNanos(reading.detection().settings().maximumObservationGapMillis());
        var head = pose.observe(poseControl, estimate, time.reliable(), time.observationNanos(), time.receivedNanos(), gap);
        boolean poseCalibrationFrame = wasCalibratingPose && head.relative().isEmpty();
        var observation = new FatigueAssessmentEngine.Observation(reading.detection(), head, time.reliable(),
                reading.fatigue().validEyeNanos(), reading.fatigue().closedEyeNanos(), reading.fatigue().validMouthNanos(),
                poseCalibrationFrame);
        long start = measure ? System.nanoTime() : 0;
        var result = assessment.observe(observation, settings, revision);
        long assessmentNanos = measure ? System.nanoTime() - start : 0;
        timeline.observe(metrics, reading.detection(), reading.calibration(), head, result,
                new SessionRecord.Configuration(reading.profile(), control.fatigue(), head.settings(),
                        result.settings(), head.calibration().neutral().orElse(null)));
        return new Reading(reading, head, result, assessmentNanos);
    }

    SessionRecord finish(long ended, SessionRecord.Completion completion) {
        return timeline.finish(statistics.finish(ended, pose, assessment), completion);
    }
}
