package com.driveralert.detection;

import com.driveralert.model.EyeMetrics;
import com.driveralert.model.MonitoringSettings;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class AdvancedBlinkStatisticsTest {
    private final DrowsinessDetector detector = new DrowsinessDetector(MonitoringSettings.defaults());

    @Test
    void preservesBlinkDefinitionAndSummarizesCompletedClosures() {
        sample(0, .30);
        sample(100, .10);
        assertEquals(1, sample(200, .30).blinkCount());
        sample(300, .10);
        sample(500, .10);
        assertEquals(2, sample(600, .30).blinkCount());
        sample(700, .10);
        sample(900, .10);
        sample(1100, .10);
        sample(1300, .10);
        assertEquals(2, sample(1500, .30).blinkCount());
        var stats = detector.eyeEvents();
        assertEquals(200, stats.averageBlinkMillis().orElseThrow());
        assertEquals(300, stats.longestBlinkMillis().orElseThrow());
        assertEquals(1, stats.extendedClosures());
        assertEquals(400, stats.averageCompletedClosureMillis().orElseThrow());
        assertEquals(800, stats.longestObservedClosureMillis().orElseThrow());
    }

    @Test
    void interruptionKeepsConfirmedExtendedClosureButCompletesNeitherBlinkNorClosure() {
        sample(0, .30);
        sample(100, .10);
        sample(200, Double.NaN);
        sample(300, .30);
        assertTrue(detector.eyeEvents().averageBlinkMillis().isEmpty());
        sample(400, .10);
        sample(600, .10);
        sample(800, .10);
        sample(1000, .10);
        sample(1200, Double.NaN);
        var stats = detector.eyeEvents();
        assertEquals(1, stats.extendedClosures());
        assertEquals(600, stats.longestObservedClosureMillis().orElseThrow());
        assertTrue(stats.averageCompletedClosureMillis().isEmpty());
        detector.reset();
        assertEquals(0, detector.eyeEvents().extendedClosures());
        assertTrue(detector.eyeEvents().longestObservedClosureMillis().isEmpty());
    }

    private com.driveralert.model.MonitoringResult sample(long time, double ear) {
        return detector.observe(new EyeMetrics(ear, ear, Double.isFinite(ear), time * 1_000_000), 30);
    }
}
