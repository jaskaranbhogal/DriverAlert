package com.driveralert.analytics;

import java.util.List;

public final class SessionComparisonService {
    public record Row(SessionRecord session, Double earWarningsPerMinute, Double yawnsPerMinute,
                      Double nodsPerMinute, Double blinksPerMinute, Double combinedPerMinute,
                      Double latestRollingClosurePercent) {}
    public record Comparison(List<Row> rows, boolean comparableScores) {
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
        return new Comparison(sessions.stream().map(SessionComparisonService::row).toList(), comparable);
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
