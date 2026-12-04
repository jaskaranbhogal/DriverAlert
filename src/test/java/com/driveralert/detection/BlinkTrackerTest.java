package com.driveralert.detection;

import com.driveralert.model.MonitoringSettings;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.assertEquals;

class BlinkTrackerTest {
    private final BlinkTracker tracker = new BlinkTracker(MonitoringSettings.defaults());

    @Test
    void countsEachNormalBlinkOnce() {
        tracker.beginClosure(true);
        assertEquals(0, tracker.count());
        tracker.reopen(120_000_000);
        tracker.reopen(120_000_000);
        assertEquals(1, tracker.count());
        tracker.beginClosure(true);
        tracker.reopen(150_000_000);
        assertEquals(2, tracker.count());
    }

    @ParameterizedTest
    @CsvSource({"59999999,0", "60000000,1", "500000000,1", "500000001,0", "2000000000,0"})
    void enforcesExactInclusiveBlinkBounds(long elapsedNanos, int expected) {
        tracker.beginClosure(true);
        tracker.reopen(elapsedNanos);
        assertEquals(expected, tracker.count());
    }

    @Test
    void discardsTrackingLossAndClosuresWithoutAnObservedOpenState() {
        tracker.beginClosure(true);
        tracker.cancelClosure();
        tracker.reopen(100_000_000);
        tracker.beginClosure(false);
        tracker.reopen(100_000_000);
        assertEquals(0, tracker.count());
    }

    @Test
    void resetClearsCountAndPendingBlink() {
        tracker.beginClosure(true);
        tracker.reopen(100_000_000);
        tracker.beginClosure(true);
        tracker.reset();
        tracker.reopen(100_000_000);
        assertEquals(0, tracker.count());
    }
}
