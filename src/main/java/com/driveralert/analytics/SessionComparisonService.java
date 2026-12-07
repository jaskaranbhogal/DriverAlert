package com.driveralert.analytics;

import java.util.List;

public final class SessionComparisonService {
    public record Row(SessionRecord session, Double earWarningsPerMinute, Double yawnsPerMinute,
                      Double nodsPerMinute, Double blinksPerMinute, Double combinedPerMinute,
                      Double latestRollingClosurePercent) {}
    public record Comparison(List<Row> rows, boolean comparableScores, boolean comparableDistraction) {
        public Comparison(List<Row> rows, boolean comparableScores) {
            this(rows, comparableScores, false);
        }

        public Comparison {
            rows = List.copyOf(rows);
        }
    }

    private SessionComparisonService() {}

    public static Comparison compare(List<SessionRecord> sessions) {
        if (sessions.stream().map(SessionRecord::id).distinct().count() < 2) {
            throw new IllegalArgumentException("Select at least two different sessions.");
        }
        var reference = sessions.getFirst().initialConfiguration();
        boolean comparable = sessions.stream().allMatch(session -> !session.summary().assessment().settingsChanged()
                && session.omittedEvents() == 0 && sameScoring(reference, session.initialConfiguration())
                && sameScoring(reference, session.finalConfiguration())
                && session.events().stream().filter(event -> event.configuration() != null)
                        .allMatch(event -> sameScoring(reference, event.configuration())));
        var vision = sessions.getFirst().distraction();
        boolean comparableDistraction = vision != null && sessions.stream().allMatch(session -> {
            var attention = session.distraction();
            return attention != null && attention.averageScore() != null
                    && java.util.Objects.equals(vision.provider(), attention.provider())
                    && vision.modelVersion().equals(attention.modelVersion())
                    && java.util.Objects.equals(vision.phoneModelVersion(), attention.phoneModelVersion())
                    && vision.settings().equals(attention.settings());
        });
        return new Comparison(sessions.stream().map(SessionComparisonService::row).toList(), comparable, comparableDistraction);
    }

    public static boolean sameScoring(SessionRecord.Configuration a, SessionRecord.Configuration b) {
        return a.assessment().equals(b.assessment()) && a.eyes().equals(b.eyes())
                && a.fatigue().equals(b.fatigue()) && a.pose().withAxes(false).equals(b.pose().withAxes(false))
                && java.util.Objects.equals(a.neutralPose(), b.neutralPose());
    }

    private static Row row(SessionRecord record) {
        var summary = record.summary();
        long duration = record.durationMillis();
        Double rolling = null;
        for (var sample : record.samples().reversed()) {
            if (sample.closurePercent() != null) {
                rolling = sample.closurePercent();
                break;
            }
        }
        return new Row(record, rate(summary.warnings(), duration), rate(summary.fatigue().potentialYawns(), duration),
                rate(summary.pose().potentialNods(), duration), rate(summary.blinks(), duration),
                rate(summary.assessment().combinedNotifications(), duration), rolling);
    }

    private static Double rate(int count, long durationMillis) {
        return durationMillis > 0 ? count * 60_000.0 / durationMillis : null;
    }
}
