package com.driveralert.evaluation;

import com.driveralert.analytics.SessionEvent;
import com.driveralert.analytics.SessionEvent.Type;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class EvaluationTest {
    @TempDir Path temporary;

    @Test
    void matchesOneToOneAndReportsSignedTimingAndLatency() {
        var references = List.of(
                new EventMatcher.Reference("A", Type.BLINK, 1000, 800L),
                new EventMatcher.Reference("B", Type.BLINK, 1100, null),
                new EventMatcher.Reference("C", Type.BLINK, 1500, 1300L));
        var prediction = event(995);
        var extra = event(2_000);
        var result = EventMatcher.match(Type.BLINK, references, List.of(extra, prediction, prediction, event(1510)), 120);
        var metrics = EvaluationMetrics.calculate(result);
        assertEquals(2, metrics.truePositives());
        assertEquals(1, metrics.falsePositives());
        assertEquals(1, metrics.falseNegatives());
        assertEquals(2.0 / 3, metrics.precision());
        assertEquals(2.0 / 3, metrics.recall());
        assertEquals(2.0 / 3, metrics.f1());
        assertEquals(2.5, metrics.meanTimingOffsetMillis());
        assertEquals(202.5, metrics.meanOnsetLatencyMillis());
    }

    @Test
    void reportsUndefinedDenominators() {
        var empty = EvaluationMetrics.calculate(EventMatcher.match(Type.BLINK, List.of(), List.of(), 0));
        assertNull(empty.precision());
        assertNull(empty.recall());
        assertNull(empty.f1());
        assertNull(empty.meanOnsetLatencyMillis());
        var missed = EvaluationMetrics.calculate(EventMatcher.match(Type.BLINK,
                List.of(new EventMatcher.Reference("reference", Type.BLINK, 0, null)), List.of(), 30));
        assertNull(missed.precision());
        assertEquals(0, missed.recall());
        assertEquals(0, missed.f1());
    }

    @Test
    void runsSharedFixtureAndProducesDeterministicEvaluationDocuments() throws Exception {
        Path manifest = Path.of("evaluation-data/manifests/synthetic-development.json");
        var first = EvaluationRunner.evaluate(manifest, temporary);
        var json = Files.readString(temporary.resolve("evaluation.json"));
        var markdown = Files.readString(temporary.resolve("evaluation.md"));
        assertEquals(first, EvaluationRunner.evaluate(manifest, temporary));
        assertEquals(json, Files.readString(temporary.resolve("evaluation.json")));
        assertEquals(markdown, Files.readString(temporary.resolve("evaluation.md")));
        assertEquals(1, first.runs().getFirst().directWarnings());
        assertEquals(3, first.runs().getLast().directWarnings());
        assertEquals(1, first.runs().getLast().combinedNotifications());
        assertFalse(json.contains("NaN"));
        assertTrue(first.runs().getFirst().trackingCoverage() < 1);
    }

    @Test
    void calculatesBenchmarkQuantilesAndDistinguishesSkippedPhases() {
        var result = PerformanceBenchmark.statistics(new long[]{9_000_000, 1_000_000, 3_000_000, 5_000_000});
        assertEquals(4.5, result.meanMillis());
        assertEquals(4, result.medianMillis());
        assertEquals(9, result.p95Millis());
        assertNull(PerformanceBenchmark.statistics(new long[0]).meanMillis());
    }

    private static SessionEvent event(long time) {
        return new SessionEvent(UUID.randomUUID(), Type.BLINK, time, 100L, SessionEvent.State.COMPLETED, Map.of(), "", null);
    }
}
