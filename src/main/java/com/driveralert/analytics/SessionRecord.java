package com.driveralert.analytics;

import com.driveralert.model.AssessmentEvidence.Indicator;
import com.driveralert.model.AssessmentSettings;
import com.driveralert.model.DetectionProfile;
import com.driveralert.model.DistractionSummary;
import com.driveralert.model.FatigueSettings;
import com.driveralert.model.HeadPoseSettings;
import com.driveralert.model.PoseAngles;
import com.driveralert.model.SessionSummary;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

public record SessionRecord(int schemaVersion, String applicationVersion, UUID id, String startedAt,
                            Completion completion, SessionSummary summary, Configuration initialConfiguration,
                            Configuration finalConfiguration, List<SessionEvent> events, List<SessionSample> samples,
                            long omittedEvents, long omittedPrioritySamples, long sampleIntervalMillis,
                            Map<Indicator, Double> averageContributionPoints, DistractionSummary distraction) {
    public static final int SCHEMA_VERSION = 3;
    public static final int MAX_EVENTS = 8_192;
    public static final int MAX_SAMPLES = 12_000;
    public enum Completion { STOPPED, END_OF_VIDEO, FAILED }

    public record Configuration(DetectionProfile eyes, FatigueSettings fatigue, HeadPoseSettings pose,
                                AssessmentSettings assessment, PoseAngles neutralPose) {
        public Configuration {
            Objects.requireNonNull(eyes);
            Objects.requireNonNull(fatigue);
            Objects.requireNonNull(pose);
            Objects.requireNonNull(assessment);
            if (neutralPose != null && !neutralPose.finite()) {
                throw new IllegalArgumentException("Neutral angles must be finite.");
            }
        }
    }

    public SessionRecord(int schemaVersion, String applicationVersion, UUID id, String startedAt,
                         Completion completion, SessionSummary summary, Configuration initialConfiguration,
                         Configuration finalConfiguration, List<SessionEvent> events, List<SessionSample> samples,
                         long omittedEvents, long omittedPrioritySamples, long sampleIntervalMillis,
                         Map<Indicator, Double> averageContributionPoints) {
        this(schemaVersion, applicationVersion, id, startedAt, completion, summary, initialConfiguration,
                finalConfiguration, events, samples, omittedEvents, omittedPrioritySamples, sampleIntervalMillis,
                averageContributionPoints, null);
    }

    public SessionRecord {
        Objects.requireNonNull(id);
        Objects.requireNonNull(completion);
        Objects.requireNonNull(summary);
        Objects.requireNonNull(summary.source());
        Objects.requireNonNull(initialConfiguration);
        Objects.requireNonNull(finalConfiguration);
        Instant.parse(startedAt);
        events = List.copyOf(events);
        samples = List.copyOf(samples);
        averageContributionPoints = Map.copyOf(averageContributionPoints);
        if (schemaVersion != SCHEMA_VERSION || !applicationVersion.matches("[0-9][0-9A-Za-z.+-]{0,39}")
                || summary.wallMillis() < 0 || summary.mediaMillis().orElse(0) < 0
                || omittedEvents < 0 || omittedPrioritySamples < 0 || sampleIntervalMillis < 1
                || events.size() > MAX_EVENTS || samples.size() > MAX_SAMPLES
                || averageContributionPoints.values().stream().anyMatch(value -> !(value >= 0 && value <= 100))) {
            throw new IllegalArgumentException("Invalid or unsupported session record.");
        }
        long previous = -1;
        var eventIds = new HashSet<UUID>();
        for (SessionEvent event : events) {
            if (event.timeMillis() < previous || !eventIds.add(event.id())) {
                throw new IllegalArgumentException("Session events must be chronological and unique.");
            }
            previous = event.timeMillis();
        }
        previous = -1;
        for (SessionSample sample : samples) {
            if (sample.timeMillis() < previous) {
                throw new IllegalArgumentException("Session samples must be chronological.");
            }
            previous = sample.timeMillis();
        }
    }

    public long durationMillis() {
        return summary.mediaMillis().orElse(summary.wallMillis());
    }
}
