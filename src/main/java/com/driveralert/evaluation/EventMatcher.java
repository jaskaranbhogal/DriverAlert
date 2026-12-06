package com.driveralert.evaluation;

import com.driveralert.analytics.SessionEvent;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

public final class EventMatcher {
    /** Expected detector confirmation/completion and the optional observed episode onset. */
    public record Reference(String id, SessionEvent.Type type, long timeMillis, Long onsetMillis) {
        public Reference {
            Objects.requireNonNull(type);
            if (id == null || !id.matches("[A-Za-z0-9_.-]{1,60}") || timeMillis < 0
                    || onsetMillis != null && (onsetMillis < 0 || onsetMillis > timeMillis)) {
                throw new IllegalArgumentException("Invalid reference event.");
            }
        }
    }

    public record Match(Reference reference, SessionEvent prediction, long offsetMillis, Long onsetLatencyMillis) {}
    public record Result(List<Match> matches, List<Reference> missed, List<SessionEvent> falsePositives) {
        public Result {
            matches = List.copyOf(matches);
            missed = List.copyOf(missed);
            falsePositives = List.copyOf(falsePositives);
        }
    }

    private EventMatcher() {}

    /** Earliest compatible predictions within a type and a symmetric, inclusive tolerance. */
    public static Result match(SessionEvent.Type type, List<Reference> reference, List<SessionEvent> predicted, long tolerance) {
        if (tolerance < 0) {
            throw new IllegalArgumentException("Event matching tolerance must be nonnegative.");
        }
        var references = reference.stream().filter(event -> event.type() == type)
                .sorted(Comparator.comparingLong(Reference::timeMillis)).toList();
        var seen = new java.util.HashSet<java.util.UUID>();
        var predictions = predicted.stream().filter(event -> event.type() == type && seen.add(event.id()))
                .sorted(Comparator.comparingLong(SessionEvent::timeMillis)).toList();
        var result = new ArrayList<Match>();
        var missed = new ArrayList<Reference>();
        var extra = new ArrayList<SessionEvent>();
        int cursor = 0;
        for (var wanted : references) {
            while (cursor < predictions.size() && predictions.get(cursor).timeMillis() - wanted.timeMillis() < -tolerance) {
                extra.add(predictions.get(cursor++));
            }
            if (cursor == predictions.size() || predictions.get(cursor).timeMillis() - wanted.timeMillis() > tolerance) {
                missed.add(wanted);
                continue;
            }
            var found = predictions.get(cursor++);
            result.add(new Match(wanted, found, found.timeMillis() - wanted.timeMillis(),
                    wanted.onsetMillis() == null ? null : found.timeMillis() - wanted.onsetMillis()));
        }
        extra.addAll(predictions.subList(cursor, predictions.size()));
        return new Result(result, missed, extra);
    }
}
