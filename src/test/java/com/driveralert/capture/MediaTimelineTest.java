package com.driveralert.capture;

import java.io.IOException;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class MediaTimelineTest {
    @Test
    void normalizesVariableRatePtsWithoutUsingWallClock() throws IOException {
        var time = new MediaTimeline(30);
        assertEquals(new MediaTimeline.Position(0, true), time.advance(-20_000));
        assertEquals(new MediaTimeline.Position(45_000_000, true), time.advance(25_000));
        assertEquals(new MediaTimeline.Position(70_000_000, true), time.advance(50_000));
        assertEquals(new MediaTimeline.Position(2_020_000_000, true), time.advance(2_000_000));
    }

    @Test
    void fillsMissingAndDuplicatePtsForDisplayWithoutBridgingTheGap() throws IOException {
        var time = new MediaTimeline(25);
        assertTrue(time.advance(0).reliable());
        assertEquals(new MediaTimeline.Position(40_000_000, false), time.advance(0));
        assertEquals(new MediaTimeline.Position(80_000_000, false), time.advance(Long.MIN_VALUE));
        assertEquals(new MediaTimeline.Position(120_000_000, true), time.advance(120_000));
    }

    @Test
    void rebasesIfAReturningPtsWouldGoBackInTime() throws IOException {
        var time = new MediaTimeline(25);
        time.advance(0);
        time.advance(0);
        assertEquals(new MediaTimeline.Position(80_000_000, false), time.advance(20_000));
        assertEquals(new MediaTimeline.Position(120_000_000, true), time.advance(60_000));
    }

    @Test
    void reportsNoSafePacingFallbackWithoutUsableRate() throws IOException {
        var time = new MediaTimeline(Double.NaN);
        time.advance(0);
        assertThrows(IOException.class, () -> time.advance(0));
    }
}
