package com.driveralert.service;

import com.driveralert.analytics.SessionRecord;
import com.driveralert.capture.FrameSource.FrameTime;
import com.driveralert.capture.InputSource;
import com.driveralert.model.EyeMetrics;
import com.driveralert.model.HeadPoseEstimate;
import com.driveralert.model.PoseAngles;
import java.util.List;
import java.util.concurrent.TimeUnit;

/** Synthetic post-vision observations use the same temporal analysis as webcam and video. */
public final class ObservationReplay {
    public record Sample(long timeMillis, boolean reliable, Double ear, Double mar, PoseAngles pose) {
        public Sample {
            if (timeMillis < 0 || timeMillis > TimeUnit.NANOSECONDS.toMillis(Long.MAX_VALUE)) {
                throw new IllegalArgumentException("Invalid replay timestamp.");
            }
        }
    }

    private ObservationReplay() {}

    public static SessionRecord run(List<Sample> samples, SessionRecord.Configuration configuration) {
        if (samples.size() < 2) {
            throw new IllegalArgumentException("At least two observations are required.");
        }
        var pipeline = new ObservationPipeline(InputSource.Type.VIDEO, 0, configuration);
        var controls = new SessionAnalysis.Control(configuration.eyes(), configuration.fatigue(), SessionAnalysis.Action.APPLY);
        var poseControl = new PoseAnalysis.Control(configuration.pose(), PoseAnalysis.Action.APPLY);
        long previous = -1;
        for (Sample sample : samples) {
            long time = TimeUnit.MILLISECONDS.toNanos(sample.timeMillis());
            if (time <= previous) {
                throw new IllegalArgumentException("Replay timestamps must increase.");
            }
            var eyes = sample.reliable() && sample.ear() != null
                    ? new EyeMetrics(sample.ear(), sample.ear(), true, time) : EyeMetrics.unavailable(time);
            var head = sample.pose() == null ? null : new HeadPoseEstimate(sample.pose(), 0, null);
            pipeline.observe(controls, poseControl, configuration.assessment(), 0, false,
                    eyes, sample.mar() == null ? Double.NaN : sample.mar(), head,
                    new FrameTime(time, time, sample.reliable()), 0, time, false);
            previous = time;
        }
        return pipeline.finish(previous, SessionRecord.Completion.END_OF_VIDEO);
    }
}
