package com.driveralert.vision;

import com.driveralert.model.VisionSettings.Provider;
import java.io.IOException;
import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.bytedeco.opencv.opencv_core.Mat;
import org.bytedeco.opencv.opencv_core.RectVector;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class AdvancedVisionTest {
    @Test
    void selectsModernAndFallsBackAfterInitializationFailure() throws Exception {
        var legacy = stub(Provider.LEGACY);
        var modern = stub(Provider.MODERN);
        assertSame(modern, VisionProvider.select(Provider.AUTO, () -> modern, () -> legacy).active());
        assertSame(legacy, VisionProvider.select(Provider.LEGACY, () -> { throw new AssertionError(); },
                () -> legacy).active());
        var fallback = VisionProvider.select(Provider.MODERN, () -> { throw new IOException("bad model"); }, () -> legacy);
        assertSame(legacy, fallback.active());
        assertTrue(fallback.detail().contains("bad model"));
    }

    @Test
    void reportsBothInitializationFailures() {
        var failure = assertThrows(IOException.class, () -> VisionProvider.select(Provider.AUTO,
                () -> { throw new IOException("missing modern"); }, () -> { throw new IOException("missing legacy"); }));
        assertEquals("missing legacy", failure.getMessage());
        assertEquals("missing modern", failure.getSuppressed()[0].getMessage());
    }

    @Test
    void mapsTopologyWithoutRequiringBothEyes() {
        var dense = new ArrayList<LandmarkDetector.Landmark>(Collections.nCopies(478, null));
        dense.set(33, new LandmarkDetector.Landmark(20, 30));
        dense.set(263, new LandmarkDetector.Landmark(70, 30));
        dense.set(1, new LandmarkDetector.Landmark(45, 45));
        dense.set(308, new LandmarkDetector.Landmark(55, 60));
        var mapped = FaceMeshGeometry.map(dense);
        assertEquals(68, mapped.size());
        assertSame(dense.get(33), mapped.get(36));
        assertSame(dense.get(263), mapped.get(45));
        assertSame(dense.get(1), mapped.get(30));
        assertSame(dense.get(308), mapped.get(64));
        assertNull(mapped.get(8));
        dense.set(263, null);
        assertSame(dense.get(308), FaceMeshGeometry.map(dense).get(64));
        assertNull(FaceMeshGeometry.map(dense).get(45));
    }

    @Test
    void projectsCropCoordinatesAndRejectsNonFinitePoints() {
        var values = FloatBuffer.allocate(1434);
        values.put(0, 128).put(1, 128).put(3, Float.NaN);
        var projected = FaceMeshGeometry.project(values, 10, 20, 120, 80, 200, 200);
        assertEquals(478, projected.size());
        assertEquals(new LandmarkDetector.Landmark(70, 60), projected.getFirst());
        assertNull(projected.get(1));
        assertTrue(FaceMeshGeometry.project(FloatBuffer.allocate(1433), 0, 0, 10, 10, 20, 20).isEmpty());
    }

    @Test
    void irisGeometryRequiresTwoOpenEyes() {
        var dense = new ArrayList<LandmarkDetector.Landmark>(Collections.nCopies(478, null));
        for (int offset : new int[] {0, 40}) {
            boolean left = offset > 0;
            dense.set(left ? 362 : 33, new LandmarkDetector.Landmark(10 + offset, 20));
            dense.set(left ? 263 : 133, new LandmarkDetector.Landmark(30 + offset, 20));
            dense.set(left ? 386 : 159, new LandmarkDetector.Landmark(20 + offset, 18));
            dense.set(left ? 374 : 145, new LandmarkDetector.Landmark(20 + offset, 22));
            dense.set(left ? 473 : 468, new LandmarkDetector.Landmark(22 + offset, 21));
        }
        var offset = FaceMeshGeometry.irisOffsets(dense).orElseThrow();
        assertEquals(.1, offset.x(), 1e-10);
        assertEquals(.05, offset.y(), 1e-10);
        dense.set(145, dense.get(159));
        assertTrue(FaceMeshGeometry.irisOffsets(dense).isEmpty());
    }

    @Test
    void decodesPhoneBoxesAndSuppressesDuplicateAndLowConfidenceRows() {
        var rows = FloatBuffer.allocate(85 * 3549);
        detect(rows, 106, 0, .90f);
        detect(rows, 107, -1, .82f);
        detect(rows, 108, -2, .20f);
        var result = PhoneDetector.decode(rows, 1280, 720, .5, .35);
        assertEquals(1, result.size());
        assertEquals(16, result.getFirst().left(), .01);
        assertEquals(16, result.getFirst().top(), .01);
        assertEquals(48, result.getFirst().right(), .01);
        assertEquals(.81, result.getFirst().confidence(), .00001);
        assertThrows(IllegalArgumentException.class, () -> PhoneDetector.decode(FloatBuffer.allocate(10), 1, 1, 1, .35));
    }

    @Test
    void samplingNeverReusesResultsAfterGapOrUnreliableTimestamp() {
        var sampler = new PhoneSampling(350);
        var phone = new PhoneDetection(0, 0, 30, 30, .9);
        assertTrue(sampler.observe(0, true, 250_000_000, () -> List.of(phone)).fresh());
        var cached = sampler.observe(90_000_000, true, 250_000_000, () -> { throw new AssertionError(); });
        assertEquals(phone, cached.boxes().getFirst());
        assertFalse(cached.fresh());
        assertFalse(sampler.observe(90_000_000, true, 250_000_000, List::of).available());
        assertFalse(sampler.observe(200_000_000, false, 250_000_000, List::of).available());
        assertTrue(sampler.observe(900_000_000, true, 250_000_000, List::of).fresh());
        assertTrue(sampler.observe(1_000_000_000, true, 250_000_000, List::of).boxes().isEmpty());
    }

    private static void detect(FloatBuffer rows, int row, int xOffset, float probability) {
        int i = row * 85;
        rows.put(i, xOffset).put(i + 2, (float) Math.log(2)).put(i + 3, (float) Math.log(2))
                .put(i + 4, .90f).put(i + 5 + 67, probability);
    }

    private static VisionProvider stub(Provider provider) {
        return new VisionProvider() {
            @Override public Provider provider() { return provider; }
            @Override public String version() { return "fixture"; }
            @Override public Reading observe(Mat frame, RectVector faces) { throw new AssertionError(); }
            @Override public void close() {}
        };
    }
}
