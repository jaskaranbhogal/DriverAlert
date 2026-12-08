package com.driveralert.vision;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class FaceTrackTest {
    @Test
    void stableFitsSkipDetectorAndRapidMovementRequestsItSooner() {
        var track = new FaceTrack();
        var first = new FaceRegion(110, 100, 180, 0);
        assertTrue(track.shouldDetect(0));
        track.detected(0);
        track.fitted(first, .97, 0);
        assertFalse(track.shouldDetect(100_000_000));
        track.fitted(new FaceRegion(128, 100, 180, .3), .99, 100_000_000);
        assertTrue(track.shouldDetect(100_000_000));
        assertTrue(track.crop().angle() > .2);
    }

    @Test
    void multipleFacesInvalidateThePreviousRegionAndRequireADetectorPass() {
        var track = new FaceTrack();
        track.detected(0);
        track.fitted(new FaceRegion(110, 100, 180, 0), .99, 0);
        assertFalse(track.ambiguous(0));
        assertFalse(track.ambiguous(1));
        assertTrue(track.ambiguous(2));
        assertNull(track.crop());
        assertTrue(track.shouldDetect(30_000_000));
    }

    @Test
    void missTriggersDetectionAndRetainsOnlyShortLivedCropThenReacquires() {
        var track = new FaceTrack();
        var first = new FaceRegion(110, 100, 180, 0);
        track.detected(0);
        track.fitted(first, .99, 0);
        track.missed(30_000_000);
        assertTrue(track.recovering());
        assertEquals(first, track.crop());
        assertTrue(track.shouldDetect(30_000_000));
        track.missed(190_000_000);
        assertFalse(track.recovering());
        assertNull(track.crop());
        var next = new FaceRegion(310, 100, 200, .4);
        track.detected(230_000_000);
        track.fitted(next, .99, 230_000_000);
        assertEquals(next, track.crop());
        track.reset();
        assertNull(track.crop());
        assertTrue(track.shouldDetect(231_000_000));
    }
}
