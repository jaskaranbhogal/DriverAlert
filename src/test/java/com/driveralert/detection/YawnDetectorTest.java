package com.driveralert.detection;

import com.driveralert.model.FatigueSettings;
import com.driveralert.model.MouthMetrics;
import com.driveralert.model.MouthMetrics.Status;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class YawnDetectorTest {
    private final YawnDetector detector = new YawnDetector(FatigueSettings.defaults(), 250);

    @Test
    void briefOpeningAndDeadBandDoNotCount() {
        assertEquals(Status.NORMAL, sample(0, .44).status());
        assertEquals(Status.MOUTH_OPEN, sample(100, .45).status());
        assertEquals(250, sample(350, .40).openingMillis());
        var closed = sample(500, .35);
        assertEquals(Status.NORMAL, closed.status());
        assertEquals(0, closed.potentialYawns());
        assertEquals(400, closed.lastCompletedOpeningMillis().orElseThrow());
    }

    @Test
    void prolongedOpeningCountsOnceAtClosureAndReliableClosureRearms() {
        assertEquals(0, open(0, 1250).potentialYawns());
        assertEquals(Status.POSSIBLE_YAWN, sample(1500, .4).status());
        assertEquals(0, open(1750, 3000).potentialYawns());
        var closed = sample(3250, .20);
        assertEquals(1, closed.potentialYawns());
        assertEquals(3250, closed.longestOpeningMillis().orElseThrow());
        assertEquals(1, open(3500, 5000).potentialYawns());
        assertEquals(2, sample(5100, .20).potentialYawns());
    }

    @Test
    void interruptedCandidatesNeedFreshDurationEvenAfterReachingTheMinimum() {
        open(0, 1250);
        assertEquals(Status.UNAVAILABLE, sample(1500, Double.NaN).status());
        assertEquals(0, open(1750, 3000).potentialYawns());
        assertEquals(Status.POSSIBLE_YAWN, sample(3250, .55).status());
        assertEquals(0, sample(3400, Double.NaN).potentialYawns());
        assertEquals(0, sample(3500, .25).potentialYawns());
        assertEquals(Status.POSSIBLE_YAWN, open(3600, 5600).status());
        assertEquals(1, sample(5650, .25).potentialYawns());
        assertEquals(1, open(5700, 7200).potentialYawns());
        assertEquals(2, sample(7300, .25).potentialYawns());
    }

    @Test
    void duplicatesUnreliableTimesAndLargeGapsBreakTiming() {
        open(0, 1250);
        assertEquals(Status.UNAVAILABLE, sample(1250, .55).status());
        assertEquals(Status.UNAVAILABLE, detector.observe(.55, 1500_000_000L, false).status());
        assertEquals(0, open(1750, 3000).potentialYawns());
        var afterGap = sample(3500, .55);
        assertEquals(0, afterGap.openingMillis());
        assertEquals(0, afterGap.potentialYawns());
    }

    @Test
    void configurationBreaksPendingTimingAndKeepsCompletedCounts() {
        open(0, 1500);
        sample(1600, .30);
        open(1750, 2500);
        detector.configure(new FatigueSettings(.55, .30, 1000, 60_000, 10_000, .70), 250);
        assertEquals(1, sample(2600, .60).potentialYawns());
        assertEquals(1, open(2850, 3600).potentialYawns());
        assertEquals(2, sample(3600 + 250, .25).potentialYawns());
    }

    @Test
    void firstQualifyingClosingFrameRecordsExactDuration() {
        open(0, 1250);
        var closed = sample(1500, .35);
        assertEquals(1, closed.potentialYawns());
        assertEquals(1500, closed.lastCompletedOpeningMillis().orElseThrow());
        assertEquals(1, sample(1550, .35).potentialYawns());
    }

    private MouthMetrics open(long from, long through) {
        for (long time = from; time < through; time += 250) {
            sample(time, .60);
        }
        return sample(through, .60);
    }

    private MouthMetrics sample(long time, double mar) {
        return detector.observe(mar, time * 1_000_000, true);
    }
}
