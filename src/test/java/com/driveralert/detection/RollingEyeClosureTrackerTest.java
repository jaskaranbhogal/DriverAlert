package com.driveralert.detection;

import com.driveralert.model.FatigueSettings;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class RollingEyeClosureTrackerTest {
    private static final long MS = 1_000_000;
    private final RollingEyeClosureTracker tracker =
            new RollingEyeClosureTracker(new FatigueSettings(.50, .35, 1500, 1000, 200, .70));

    @Test
    void defaultsWarmUpForTenSecondsAndFullyClosedStaysAtOneHundredPercent() {
        var defaults = new RollingEyeClosureTracker(FatigueSettings.defaults());
        for (int time = 0; time < 10_000; time += 250) {
            assertTrue(Double.isNaN(observe(defaults, time, true, true, false).closurePercent()));
        }
        var warm = observe(defaults, 10_000, true, true, false);
        assertEquals(100, warm.closurePercent());
        assertEquals(1, warm.coverage());
        assertEquals(0, warm.eventsPerMinute());
    }

    @Test
    void weightsVariableIntervalsAndTrimsClosedTimePartiallyAtTheBoundary() {
        sample(0, true, true);
        sample(100, true, true);
        sample(200, true, false);
        sample(375, true, false);
        sample(600, true, false);
        sample(800, true, false);
        assertEquals(20, sample(1000, true, false).closurePercent());
        var trimmed = sample(1125, true, false);
        assertEquals(7.5, trimmed.closurePercent());
        assertEquals(1, trimmed.coverage());
        assertEquals(0, sample(1250, true, false).closurePercent());
    }

    @Test
    void excludesLossAndGapsFromBothNumeratorAndDenominator() {
        sample(0, true, false);
        sample(100, true, false);
        sample(200, false, false);
        sample(300, true, true);
        var beforeGap = sample(400, true, true);
        assertEquals(.50, beforeGap.coverage());
        assertTrue(Double.isNaN(beforeGap.closurePercent()));
        var afterGap = sample(900, true, true);
        assertEquals(0, afterGap.validIntervalNanos());
        assertEquals(2.0 / 9, afterGap.coverage(), 1e-12);
    }

    @Test
    void ratesUseTrackedTimeAndExpireAtConfirmationTimestamp() {
        sample(0, true, true);
        observe(tracker, 100, true, false, true);
        var sample = sample(250, true, false);
        assertEquals(240, sample.eventsPerMinute());
        for (int time = 450; time <= 1050; time += 200) {
            sample = sample(time, true, false);
        }
        assertEquals(60, sample.eventsPerMinute());
        assertEquals(0, sample(1100, true, false).eventsPerMinute());
    }

    @Test
    void invalidOrderBreaksContinuityWithoutRecountingTime() {
        sample(100, true, false);
        sample(200, true, false);
        assertEquals(0, sample(200, true, true).validIntervalNanos());
        assertEquals(0, sample(175, true, true).validIntervalNanos());
        assertEquals(0, sample(300, true, true).validIntervalNanos());
        var result = sample(400, true, true);
        assertEquals(100 * MS, result.closedIntervalNanos());
        assertEquals(2.0 / 3, result.coverage());
    }

    @Test
    void capsMemoryEvenWhenTheStateTogglesAtUnrealisticTimestampResolution() {
        var dense = new RollingEyeClosureTracker(FatigueSettings.defaults());
        for (int i = 0; i < 2 * RollingEyeClosureTracker.MAX_INTERVALS; i++) {
            dense.observe(i, true, i % 2 == 0, false, 250 * MS);
        }
        assertEquals(RollingEyeClosureTracker.MAX_INTERVALS, dense.intervalCount());
    }

    private RollingEyeClosureTracker.Reading sample(long time, boolean valid, boolean closed) {
        return observe(tracker, time, valid, closed, false);
    }

    private static RollingEyeClosureTracker.Reading observe(RollingEyeClosureTracker tracker, long time,
                                                             boolean valid, boolean closed, boolean event) {
        return tracker.observe(time * MS, valid, closed, event, 250 * MS);
    }
}
