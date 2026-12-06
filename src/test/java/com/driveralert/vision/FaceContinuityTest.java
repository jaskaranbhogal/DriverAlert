package com.driveralert.vision;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class FaceContinuityTest {
    @Test
    void rejectsAbruptSwitchThenLetsNewSubjectReacquire() {
        var continuity = new FaceContinuity();
        assertTrue(continuity.observe(new FaceContinuity.Box(50, 50, 60), 0, 250));
        assertTrue(continuity.observe(new FaceContinuity.Box(57, 52, 61), 40, 250));
        assertFalse(continuity.observe(new FaceContinuity.Box(220, 50, 60), 80, 250));
        assertTrue(continuity.observe(new FaceContinuity.Box(220, 50, 60), 120, 250));
        assertFalse(continuity.observe(null, 160, 250));
        assertTrue(continuity.observe(new FaceContinuity.Box(40, 40, 55), 200, 250));
    }

    @Test
    void rejectsNonmonotonicTimeAndAcceptsNewEvidenceAfterLongGap() {
        var continuity = new FaceContinuity();
        var box = new FaceContinuity.Box(0, 0, 100);
        assertTrue(continuity.observe(box, 50, 100));
        assertFalse(continuity.observe(box, 50, 100));
        assertTrue(continuity.observe(box, 120, 100));
        assertTrue(continuity.observe(new FaceContinuity.Box(1000, 1000, 200), 350, 100));
    }
}
