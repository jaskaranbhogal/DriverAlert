package com.driveralert.vision;

import com.driveralert.vision.LandmarkDetector.Landmark;
import org.junit.jupiter.api.Test;
import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.Collections;

import static org.junit.jupiter.api.Assertions.*;

class MeshMouthTest {
    @Test
    void usesNativeInnerLipPairsAndMeasuresWithoutEyeLandmarks() {
        assertArrayEquals(new int[] {78, 191, 80, 81, 82, 13, 312, 311, 310, 415, 308}, MeshMouth.contour(true));
        assertArrayEquals(new int[] {78, 95, 88, 178, 87, 14, 317, 402, 318, 324, 308}, MeshMouth.contour(false));
        var points = mouth(.36, 1, 0);
        assertEquals(.36, MeshMouth.measure(points).opening(), 1e-5);
        assertEquals(1, MeshMouth.measure(points).geometry());
        points.set(81, null);
        assertEquals(.36, MeshMouth.measure(points).opening(), 1e-5);
        assertEquals(.8, MeshMouth.measure(points).geometry());
    }

    @Test
    void normalizationIsInvariantToDistanceAndRoll() {
        assertEquals(.36, MeshMouth.measure(mouth(.36, .65, .8)).opening(), 1e-5);
        assertEquals(.36, MeshMouth.measure(mouth(.36, 2.0, -.5)).opening(), 1e-5);
        assertEquals(0, MeshMouth.measure(mouth(0, 1, 0)).opening(), 1e-5);
    }

    @Test
    void rejectsSwappedRailsCollapsedCornersAndMissingCentralPair() {
        var points = mouth(.40, 1, 0);
        points.set(14, new Landmark(100, 20));
        assertTrue(Double.isNaN(MeshMouth.measure(points).opening()));
        points = mouth(.40, 1, 0);
        points.set(308, points.get(78));
        assertTrue(Double.isNaN(MeshMouth.measure(points).opening()));
        points = mouth(.40, 1, 0);
        points.set(13, null);
        assertTrue(Double.isNaN(MeshMouth.measure(points).opening()));
    }

    @Test
    void projectsRotatedPaddedCropsBackIntoFrameCoordinates() {
        var output = FloatBuffer.allocate(1434);
        output.put(0, 192).put(1, 128);
        output.put(3, 0).put(4, 256);
        var points = FaceMeshGeometry.project(output, new FaceRegion(50, 55, 120, Math.PI / 2), 200, 200);
        assertEquals(new Landmark(50, 85), points.getFirst());
        assertNull(points.get(1));
    }

    private static ArrayList<Landmark> mouth(double opening, double scale, double rotation) {
        var points = new ArrayList<Landmark>(Collections.nCopies(478, null));
        place(points, 78, -25, 15, scale, rotation);
        place(points, 308, 25, 15, scale, rotation);
        place(points, 10, 0, -45, scale, rotation);
        place(points, 152, 0, 40, scale, rotation);
        int[] upper = {81, 82, 13, 312, 311};
        int[] lower = {178, 87, 14, 317, 402};
        for (int i = 0; i < upper.length; i++) {
            place(points, upper[i], (i - 2) * 8, 15, scale, rotation);
            place(points, lower[i], (i - 2) * 8, 15 + opening * 50, scale, rotation);
        }
        return points;
    }

    private static void place(ArrayList<Landmark> points, int index, double x, double y, double scale, double a) {
        points.set(index, new Landmark((float) (100 + scale * (Math.cos(a) * x - Math.sin(a) * y)),
                (float) (100 + scale * (Math.sin(a) * x + Math.cos(a) * y))));
    }
}
