package com.driveralert.ui;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class FatigueChartHistoryTest {
    @Test
    void unavailableObservationsAndSkippedLossMarkersBreakTraceWithoutPlottingZero() {
        var history = new EarHistory();
        history.observe(0, .6, 250);
        history.observe(100_000_000, Double.NaN, 250);
        history.observe(200_000_000, .5, 250);
        history.breakTrace();
        history.observe(300_000_000, .4, 250);
        assertEquals(3, history.points().size());
        assertTrue(history.points().stream().allMatch(EarHistory.Point::startsSegment));
        assertEquals(.5, history.points().get(1).ear());
        assertEquals("—", DashboardReadings.metric(true, Double.NaN, "%.1f%%"));
        assertEquals("50.0%", DashboardReadings.metric(true, 50, "%.1f%%"));
    }
}
