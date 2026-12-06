package com.driveralert.evaluation;

import com.driveralert.analytics.SessionRecord;
import com.driveralert.capture.InputSource;
import com.driveralert.model.MonitoringSettings;
import com.driveralert.service.MonitoringService;
import com.driveralert.service.MonitoringService.FramePerformance;
import java.io.IOException;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

final class VideoAnalysis {
    private VideoAnalysis() {}

    static SessionRecord run(Path clip, Path models, SessionRecord.Configuration config,
                             boolean paced, Consumer<FramePerformance> sampling)
            throws IOException, InterruptedException {
        try (var monitoring = new MonitoringService(models, MonitoringSettings.defaults(), paced, sampling)) {
            monitoring.selectSource(InputSource.video(clip));
            monitoring.configure(config.eyes(), config.fatigue());
            monitoring.configurePose(config.pose());
            monitoring.configureAssessment(config.assessment());
            if (!monitoring.start()) {
                throw new IOException("Could not start video analysis.");
            }
            while (true) {
                var snapshot = monitoring.latest();
                if (snapshot.state() == MonitoringService.State.COMPLETED) {
                    return monitoring.completedRecord();
                }
                if (snapshot.state() == MonitoringService.State.FAILED) {
                    throw new IOException(snapshot.error());
                }
                if (snapshot.isStale(System.nanoTime())) {
                    throw new IOException("Recorded analysis stopped publishing frames.");
                }
                TimeUnit.MILLISECONDS.sleep(25);
            }
        }
    }
}
