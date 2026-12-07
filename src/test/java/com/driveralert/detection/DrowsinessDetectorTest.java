package com.driveralert.detection;

import com.driveralert.model.DriverStatus;
import com.driveralert.model.EyeMetrics;
import com.driveralert.model.MonitoringResult;
import com.driveralert.model.MonitoringSettings;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static com.driveralert.model.DriverStatus.CAUTION;
import static com.driveralert.model.DriverStatus.DROWSINESS_WARNING;
import static com.driveralert.model.DriverStatus.EYES_CLOSED;
import static com.driveralert.model.DriverStatus.MONITORING;
import static com.driveralert.model.DriverStatus.TRACKING_LOST;
import static java.util.concurrent.TimeUnit.MILLISECONDS;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DrowsinessDetectorTest {
    private final DrowsinessDetector detector = new DrowsinessDetector(MonitoringSettings.defaults());

    @Test
    void openEyesThenNormalBlinkCountsOnlyOnReopening() {
        expect(MONITORING, 0, observe(0, 0.30));
        expect(EYES_CLOSED, 0, observe(10, 0.10));
        var stillClosed = observe(100, 0.10);
        expect(EYES_CLOSED, 90, stillClosed);
        assertEquals(0, stillClosed.blinkCount());
        var reopened = observe(130, 0.30);
        expect(MONITORING, 0, reopened);
        assertEquals(1, reopened.blinkCount());
        assertEquals(0, reopened.warningCount());
        assertEquals(1, observe(160, 0.30).blinkCount());
    }

    @ParameterizedTest
    @ValueSource(ints = {33, 40, 50})
    void countsClearlySampledOneFrameBlinksAtWebcamCadences(int interval) {
        observe(0, .30);
        observe(interval, .12);
        assertEquals(1, observe(interval * 2L, .30).blinkCount());
        assertEquals(interval, detector.eyeEvents().averageBlinkMillis().orElseThrow());
        assertEquals(1, observe(interval * 3L, .30).blinkCount());
    }

    @Test
    void rejectsShortUnilateralBorderlineAndUnbracketedDips() {
        observe(0, .30);
        detector.observe(new EyeMetrics(.12, .26, true, MILLISECONDS.toNanos(40)), 25);
        assertEquals(0, observe(80, .30).blinkCount());
        observe(120, .195);
        assertEquals(0, observe(160, .30).blinkCount());
        observe(177, .12);
        assertEquals(0, observe(194, .30).blinkCount());
        observe(310, .12);
        assertEquals(0, observe(350, .30).blinkCount());
        observe(390, .12);
        detector.observe(EyeMetrics.unavailable(MILLISECONDS.toNanos(410)), 25);
        assertEquals(0, observe(430, .30).blinkCount());
    }

    @Test
    void honorsIrregularFrameTimingAndCountsMultiFrameBlinksAtHigherRates() {
        observe(0, .30);
        observe(32, .12);
        assertEquals(1, observe(75, .30).blinkCount());
        assertEquals(37, detector.eyeEvents().lastCompletedBlinkMillis().orElseThrow());
        observe(92, .12);
        observe(109, .12);
        observe(125, .12);
        observe(142, .12);
        assertEquals(2, observe(159, .30).blinkCount());
        assertEquals(67, detector.eyeEvents().lastCompletedBlinkMillis().orElseThrow());
    }

    @Test
    void cautionAndWarningUseExactBoundariesAndCountOncePerEpisode() {
        observe(0, 0.30);
        for (int start : new int[] {100, 2_600}) {
            if (start > 100) {
                observe(start - 100, 0.30);
            }
            for (int offset = 0; offset <= 750; offset += 250) {
                expect(EYES_CLOSED, offset, observe(start + offset, 0.12));
            }
            expect(EYES_CLOSED, 999, observe(start + 999, 0.12));
            expect(CAUTION, 1_000, observe(start + 1_000, 0.12));
            for (int offset = 1_250; offset <= 1_750; offset += 250) {
                expect(CAUTION, offset, observe(start + offset, 0.12));
            }
            expect(CAUTION, 1_999, observe(start + 1_999, 0.12));
            var warning = observe(start + 2_000, 0.12);
            expect(DROWSINESS_WARNING, 2_000, warning);
            int events = start == 100 ? 1 : 2;
            assertEquals(events, warning.warningCount());
            assertEquals(events, observe(start + 2_100, 0.12).warningCount());
            var reopened = observe(start + 2_200, 0.30);
            expect(MONITORING, 0, reopened);
            assertEquals(events, reopened.warningCount());
            assertEquals(0, reopened.blinkCount());
        }
    }

    @Test
    void usesHysteresisAndInitializesAnUnclassifiedBandAsOpen() {
        expect(MONITORING, 0, observe(0, 0.21));
        expect(MONITORING, 0, observe(10, 0.20));
        expect(EYES_CLOSED, 0, observe(20, 0.199));
        expect(EYES_CLOSED, 40, observe(60, 0.21));
        expect(EYES_CLOSED, 50, observe(70, 0.229));
        expect(MONITORING, 0, observe(80, 0.23));
    }

    @Test
    void initiallyClosedAndReacquiredClosedEyesDoNotCountAsBlinks() {
        expect(EYES_CLOSED, 0, observe(0, 0.10));
        assertEquals(0, observe(150, 0.26).blinkCount());
        observe(200, 0.10);
        expect(TRACKING_LOST, 0, detector.observe(EyeMetrics.unavailable(MILLISECONDS.toNanos(210)), 20));
        expect(EYES_CLOSED, 0, observe(900, 0.10));
        assertEquals(0, observe(1_020, 0.26).blinkCount());
    }

    @ParameterizedTest
    @ValueSource(doubles = {Double.NaN, -0.01, Double.POSITIVE_INFINITY})
    void invalidMeasurementsCancelClosureAndClearEar(double ear) {
        observe(0, 0.30);
        observe(10, 0.10);
        var lost = observe(90, ear);
        expect(TRACKING_LOST, 0, lost);
        assertFalse(lost.eyeMetrics().trackingValid());
        assertTrue(Double.isNaN(lost.eyeMetrics().averageEAR()));
        assertEquals(0, observe(130, 0.30).blinkCount());
    }

    @Test
    void aGapReportsTrackingLossAndSeedsAFreshClosedInterval() {
        observe(0, 0.30);
        observe(50, 0.10);
        expect(EYES_CLOSED, 250, observe(300, 0.10));
        var lost = observe(3_000, 0.10);
        expect(TRACKING_LOST, 0, lost);
        assertFalse(lost.eyeMetrics().trackingValid());
        assertEquals(0, lost.warningCount());
        expect(EYES_CLOSED, 100, observe(3_100, 0.10));
        assertEquals(0, observe(3_200, 0.30).blinkCount());
    }

    @Test
    void trackingLossClearsWarningAndRetainsSessionTotal() {
        for (int t = 0; t <= 2_000; t += 250) {
            observe(t, 0.10);
        }
        var lost = detector.observe(EyeMetrics.unavailable(MILLISECONDS.toNanos(2_100)), 20);
        expect(TRACKING_LOST, 0, lost);
        assertEquals(1, lost.warningCount());
        var reacquired = observe(2_200, 0.10);
        expect(EYES_CLOSED, 0, reacquired);
        assertEquals(1, reacquired.warningCount());
    }

    @ParameterizedTest
    @ValueSource(longs = {100, 99})
    void duplicateOrRegressingTimestampDiscardsAffectedObservation(long badTime) {
        observe(80, 0.30);
        observe(100, 0.10);
        expect(TRACKING_LOST, 0, observe(badTime, 0.10));
        expect(EYES_CLOSED, 0, observe(90, 0.10));
        assertEquals(0, observe(230, 0.30).blinkCount());
    }

    @Test
    void resetClearsTotalsAndTimingAcrossSessions() {
        observe(0, 0.30);
        observe(20, 0.10);
        assertEquals(1, observe(120, 0.30).blinkCount());
        for (int t = 200; t <= 2_200; t += 250) {
            observe(t, 0.10);
        }
        assertEquals(1, observe(2_300, 0.10).warningCount());

        detector.reset();

        var fresh = observe(0, 0.10);
        expect(EYES_CLOSED, 0, fresh);
        assertEquals(0, fresh.blinkCount());
        assertEquals(0, fresh.warningCount());
    }

    @Test
    void usesCustomThresholdsAndDurationsIncludingDirectWarning() {
        var settings = new MonitoringSettings(0.30, 0.35, 10, 20, 100, 200, 250);
        var custom = new DrowsinessDetector(settings);
        expect(MONITORING, 0, custom.observe(new EyeMetrics(0.40, 0.40, true, -10_000_000), 30));
        expect(EYES_CLOSED, 0, custom.observe(new EyeMetrics(0.29, 0.29, true, 0), 30));
        var warning = custom.observe(new EyeMetrics(0.33, 0.33, true, 200_000_000), 30);
        expect(DROWSINESS_WARNING, 200, warning);
        assertEquals(1, warning.warningCount());
        assertEquals(settings, warning.settings());
        assertEquals(30, warning.framesPerSecond());
        expect(MONITORING, 0, custom.observe(new EyeMetrics(0.35, 0.35, true, 210_000_000), 30));
    }

    private MonitoringResult observe(long millis, double ear) {
        return detector.observe(new EyeMetrics(ear, ear, true, MILLISECONDS.toNanos(millis)), 20);
    }

    private static void expect(DriverStatus status, long elapsed, MonitoringResult result) {
        assertEquals(status, result.status());
        assertEquals(elapsed, result.eyeClosureMillis());
    }
}
