package com.driveralert.analytics;

import com.driveralert.capture.InputSource;
import com.driveralert.detection.CalibrationService;
import com.driveralert.model.AssessmentSettings;
import com.driveralert.model.DetectionProfile;
import com.driveralert.model.EyeMetrics;
import com.driveralert.model.FatigueAssessment;
import com.driveralert.model.FatigueSettings;
import com.driveralert.model.HeadPoseMetrics;
import com.driveralert.model.HeadPoseSettings;
import com.driveralert.model.SessionSummary;
import com.driveralert.detection.DrowsinessDetector;
import com.driveralert.export.SessionExports;
import com.driveralert.service.ObservationReplay;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.OptionalLong;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

public class SessionTimelineTest {
    public static SessionRecord.Configuration defaults() {
        return new SessionRecord.Configuration(DetectionProfile.defaults(), FatigueSettings.defaults(),
                HeadPoseSettings.defaults(), AssessmentSettings.defaults(), null);
    }

    public static SessionSummary summary(long duration) {
        return new SessionSummary(InputSource.Type.VIDEO, duration, OptionalLong.of(duration), 0, 0, 0,
                OptionalLong.empty(), Double.NaN, OptionalLong.empty(), OptionalLong.empty(),
                Double.NaN, DetectionProfile.defaults(), false, false);
    }

    @Test
    void recordsCompletedYawnDurationWithoutSuppressingEyeWarnings(@TempDir Path reports) throws IOException {
        var observations = new ArrayList<ObservationReplay.Sample>();
        for (int time = 0; time <= 4500; time += 100) {
            double mar = time >= 1300 && time < 2800 ? .60 : .20;
            double ear = time >= 1800 && time < 4100 ? .10 : .30;
            observations.add(new ObservationReplay.Sample(time, true, ear, mar, null));
        }
        var session = ObservationReplay.run(observations, defaults());
        var yawns = session.events().stream().filter(event -> event.type() == SessionEvent.Type.YAWN).toList();
        assertEquals(1, yawns.size());
        assertEquals(SessionEvent.State.COMPLETED, yawns.getFirst().state());
        assertEquals(2800, yawns.getFirst().timeMillis());
        assertEquals(1500, yawns.getFirst().durationMillis());
        assertEquals(1, session.summary().fatigue().potentialYawns());
        assertEquals(1, session.events().stream().filter(event -> event.type() == SessionEvent.Type.EAR_WARNING).count());
        assertTrue(session.events().stream().noneMatch(event -> event.type() == SessionEvent.Type.BLINK));
        var eventCsv = reports.resolve("events.csv");
        SessionExports.write(eventCsv, SessionExports.Format.EVENTS, List.of(session));
        assertTrue(Files.readString(eventCsv).contains("\"YAWN\",\"2800\",\"1500\",\"COMPLETED\""));
    }

    @Test
    void capturesTransientWarningAndTrackingTransitionsWithoutPolling() {
        var config = defaults();
        var timeline = new SessionTimeline(InputSource.Type.VIDEO, 0, config);
        var detector = new DrowsinessDetector(config.eyes().effective());
        for (int i = 0; i <= 28; i++) {
            long time = i * 100_000_000L;
            double ear = i == 0 || i >= 25 ? .31 : .1;
            var eyes = i == 27 ? EyeMetrics.unavailable(time) : new EyeMetrics(ear, ear, true, time);
            timeline.observe(eyes, detector.observe(eyes, 10), CalibrationService.Progress.idle(),
                    HeadPoseMetrics.empty(config.pose()), FatigueAssessment.idle(config.assessment(), time), config);
        }
        var session = timeline.finish(summary(2800), SessionRecord.Completion.END_OF_VIDEO);
        var events = session.events();
        assertEquals(List.of(SessionEvent.Type.EAR_CAUTION, SessionEvent.Type.EAR_WARNING,
                SessionEvent.Type.TRACKING_LOST, SessionEvent.Type.TRACKING_RECOVERED),
                events.stream().map(SessionEvent::type).toList());
        assertEquals(2100, events.get(1).timeMillis());
        assertEquals(2000, events.get(1).durationMillis());
        assertTrue(session.samples().stream().anyMatch(sample -> sample.timeMillis() == 2700 && sample.ear() == null));
    }

    @Test
    void boundsPriorityRetentionAndDisclosesOverflow() {
        var config = defaults();
        var timeline = new SessionTimeline(InputSource.Type.VIDEO, 0, config);
        var detector = new DrowsinessDetector(config.eyes().effective());
        for (int i = 0; i < SessionRecord.MAX_SAMPLES + 50; i++) {
            long time = i * 100_000_000L;
            var eyes = i % 2 == 0 ? EyeMetrics.unavailable(time) : new EyeMetrics(.3, .3, true, time);
            timeline.observe(eyes, detector.observe(eyes, 10), CalibrationService.Progress.idle(),
                    HeadPoseMetrics.empty(config.pose()), FatigueAssessment.idle(config.assessment(), time), config);
        }
        var record = timeline.finish(summary(2_000_000), SessionRecord.Completion.END_OF_VIDEO);
        assertEquals(SessionRecord.MAX_EVENTS, record.events().size());
        assertEquals(SessionRecord.MAX_SAMPLES, record.samples().size());
        assertTrue(record.omittedEvents() > 0);
        assertTrue(record.omittedPrioritySamples() > 0);
    }

    @Test
    void documentsAppliedConfigurationAndLabelsNonEquivalentScores() {
        var config = defaults();
        var changed = new SessionRecord.Configuration(config.eyes().calibrated(.35), config.fatigue(),
                config.pose(), config.assessment(), null);
        var timeline = new SessionTimeline(InputSource.Type.VIDEO, 0, config);
        var reading = new DrowsinessDetector(changed.eyes().effective());
        var eyes = new EyeMetrics(.3, .3, true, 200_000_000);
        for (int index = 0; index < 2; index++) {
            timeline.observe(eyes, reading.observe(eyes, 10), CalibrationService.Progress.idle(),
                    HeadPoseMetrics.empty(config.pose()), FatigueAssessment.idle(config.assessment(), 0), changed);
        }
        var edited = timeline.finish(summary(200), SessionRecord.Completion.END_OF_VIDEO);
        var unedited = new SessionTimeline(InputSource.Type.VIDEO, 0, config)
                .finish(summary(0), SessionRecord.Completion.END_OF_VIDEO);
        assertEquals(1, edited.events().stream().filter(event -> event.type() == SessionEvent.Type.SETTINGS_CHANGED).count());
        assertEquals(changed, edited.finalConfiguration());
        var comparison = SessionComparisonService.compare(List.of(edited, unedited));
        assertFalse(comparison.comparableScores());
        assertNull(comparison.rows().getLast().earWarningsPerMinute());
    }
}
