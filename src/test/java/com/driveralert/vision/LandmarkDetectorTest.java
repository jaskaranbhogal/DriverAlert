package com.driveralert.vision;

import com.driveralert.vision.LandmarkDetector.Landmark;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LandmarkDetectorTest {
    @Test
    void acceptsCompleteInFrameLandmarksWithUsableEyes() {
        assertTrue(LandmarkDetector.usable(completeLandmarks(), 100, 100));
    }

    @Test
    void rejectsMissingNonFiniteAndOutOfFramePoints() {
        assertFalse(LandmarkDetector.usable(List.of(), 100, 100));
        var points = completeLandmarks();
        for (Landmark invalid : new Landmark[] {null, new Landmark(Float.NaN, 30), new Landmark(100, 30)}) {
            points.set(0, invalid);
            assertFalse(LandmarkDetector.usable(points, 100, 100));
        }
    }

    @Test
    void rejectsACollapsedEye() {
        var points = completeLandmarks();
        points.set(45, points.get(42));
        assertFalse(LandmarkDetector.usable(points, 100, 100));
    }

    private static List<Landmark> completeLandmarks() {
        var points = new ArrayList<Landmark>();
        for (int i = 0; i < 68; i++) {
            points.add(new Landmark(i, 30));
        }
        return points;
    }
}
