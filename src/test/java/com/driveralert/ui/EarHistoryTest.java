package com.driveralert.ui;

import com.driveralert.model.EyeMetrics;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class EarHistoryTest {
    private static final long MAX_GAP = 250;

    @Test
    void samplesAtTenHertzWithoutDuplicates() {
        var history = new EarHistory();
        for (int i = 0; i <= 10; i++) {
            history.observe(eyes(i * 20), MAX_GAP);
            history.observe(eyes(i * 20), MAX_GAP);
        }
        assertEquals(3, history.points().size());
        assertEquals(nanos(200), history.points().getLast().timestampNanos());
        assertFalse(history.points().getLast().startsSegment());
    }

    @Test
    void missingMeasurementsBreakTheTraceEvenBetweenSampleTicks() {
        var history = new EarHistory();
        history.observe(eyes(-100), MAX_GAP);
        history.observe(EyeMetrics.unavailable(nanos(-95)), MAX_GAP);
        history.observe(eyes(-90), MAX_GAP);
        history.observe(eyes(0), MAX_GAP);

        var points = history.points();
        assertEquals(2, points.size());
        assertTrue(points.getLast().startsSegment());
        assertEquals(0.3, points.getLast().ear(), 0.000001);
    }

    @Test
    void stalePollOnTheSameTimestampBreaksTheTraceWithoutAddingAValue() {
        var history = new EarHistory();
        history.observe(eyes(0), MAX_GAP);
        history.observe(EyeMetrics.unavailable(0), MAX_GAP);
        history.observe(EyeMetrics.unavailable(0), MAX_GAP);
        history.observe(eyes(100), MAX_GAP);
        assertEquals(2, history.points().size());
        assertTrue(history.points().getLast().startsSegment());
    }

    @Test
    void longObservationGapBreaksTheTrace() {
        var history = new EarHistory();
        history.observe(eyes(0), MAX_GAP);
        history.observe(eyes(250), MAX_GAP);
        history.observe(eyes(501), MAX_GAP);

        var points = history.points();
        assertFalse(points.get(1).startsSegment());
        assertTrue(points.get(2).startsSegment());
    }

    @Test
    void expiresOldSamplesAndStaysBoundedInLongSessions() {
        var history = new EarHistory();
        for (int i = 0; i <= 1000; i++) {
            history.observe(eyes(i * 100), MAX_GAP);
        }
        assertEquals(EarHistory.MAX_SAMPLES, history.points().size());
        assertEquals(nanos(55_000), history.points().getFirst().timestampNanos());

        history.expire(nanos(100_001));
        assertEquals(nanos(55_100), history.points().getFirst().timestampNanos());
        history.expire(nanos(145_001));
        assertTrue(history.points().isEmpty());
    }

    @Test
    void startingOverDropsSamplesAndTimestampHistory() {
        var history = new EarHistory();
        history.observe(eyes(1000), MAX_GAP);
        history.clear();
        assertTrue(history.points().isEmpty());
        history.observe(eyes(-1000), MAX_GAP);
        assertEquals(nanos(-1000), history.points().getFirst().timestampNanos());
        assertTrue(history.points().getFirst().startsSegment());
    }

    private static EyeMetrics eyes(long millis) {
        return new EyeMetrics(0.2, 0.4, true, nanos(millis));
    }

    private static long nanos(long millis) {
        return TimeUnit.MILLISECONDS.toNanos(millis);
    }
}
