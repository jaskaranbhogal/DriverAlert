package com.driveralert.assessment;

import com.driveralert.model.*;
import java.util.List;
import org.junit.jupiter.api.Test;

import static com.driveralert.assessment.FatigueAssessmentEngineTest.*;
import static org.junit.jupiter.api.Assertions.*;

class FatigueScoringTest {
    @Test
    void weightsCapsAndOverlapMatchPublishedContributions() {
        var settings = config(AssessmentSettings.defaults().weights(), 1000);
        var window = new EvidenceWindow(0, ms(1000));
        int all = EvidenceWindow.EYES | EvidenceWindow.CLOSED | EvidenceWindow.MOUTH | EvidenceWindow.POSE;
        for (int t = 100; t <= 1000; t += 100) {
            window.advance(ms(t), ms(100), all, new EvidenceWindow.Events(1, 500, 1, 1, 1));
        }
        var last = detection(1000, true, true, 2000, 10, 10, 10);
        var overlap = FatigueScoreCalculator.calculate(settings, last, window, true, true, true, true);
        assertEquals(List.of(35.0, 0.0, 15.0, 10.0, 10.0), overlap.stream().map(AssessmentEvidence::points).toList());
        var reopened = FatigueScoreCalculator.calculate(settings, detection(1000, true, true, 0, 10, 10, 10),
                window, true, true, true, false);
        assertEquals(List.of(0.0, 30.0, 15.0, 10.0, 10.0), reopened.stream().map(AssessmentEvidence::points).toList());
        assertTrue(overlap.stream().allMatch(item -> item.points() >= 0 && item.points() <= item.weight()));
    }

    @Test
    void activeExtendedEpisodeIsRemovedFromItsSecondContribution() {
        var settings = config(AssessmentSettings.defaults().weights(), 1000);
        var window = new EvidenceWindow(0, ms(1000));
        window.advance(ms(100), ms(100), EvidenceWindow.EYES, new EvidenceWindow.Events(0, 0, 1, 0, 0));
        var closed = detection(100, true, true, 750, 0, 1, 0);
        assertEquals(0, FatigueScoreCalculator.calculate(settings, closed, window, true, true, true, true).get(3).points());
        assertEquals(10.0 / 3,
                FatigueScoreCalculator.calculate(settings, closed, window, true, true, true, false).get(3).points(), 1e-10);
    }

    @Test
    void evidenceTrimsPartialIntervalsAndCapsStorage() {
        var window = new EvidenceWindow(0, 1000);
        window.advance(400, 400, EvidenceWindow.EYES | EvidenceWindow.CLOSED, EvidenceWindow.Events.NONE);
        window.advance(650, 250, EvidenceWindow.EYES, EvidenceWindow.Events.NONE);
        window.advance(1150, 500, 0, EvidenceWindow.Events.NONE);
        assertEquals(500, window.eyes());
        assertEquals(250, window.closed());
        assertEquals(.5, window.coverage(window.eyes()));

        var capped = new EvidenceWindow(0, 1_000_000);
        for (int i = 1; i <= EvidenceWindow.MAX_INTERVALS * 2; i++) {
            capped.advance(i, 1, i % 2 == 0 ? EvidenceWindow.EYES : EvidenceWindow.MOUTH, EvidenceWindow.Events.NONE);
        }
        assertEquals(EvidenceWindow.MAX_INTERVALS, capped.intervalCount());
        assertEquals(.25, capped.coverage(capped.eyes()));
    }

    @Test
    void rejectsInvalidSettingsAndAllowsZeroWeights() {
        assertThrows(IllegalArgumentException.class, () -> new AssessmentSettings.Weights(50, 0, 10, 10, 10));
        assertThrows(IllegalArgumentException.class, () -> new AssessmentSettings.Weights(Double.NaN, 30, 15, 10, 10));
        assertThrows(IllegalArgumentException.class, () -> new AssessmentSettings.Weights(36, 30, 15, 20, -1));
        var weights = new AssessmentSettings.Weights(0, 0, 0, 0, 100);
        assertThrows(IllegalArgumentException.class, () -> config(weights, 99));
        assertThrows(IllegalArgumentException.class,
                () -> new AssessmentSettings(weights, 1000, 100, 1.1, 25, 50, 75, 5, 0, 0, 0, true, false));
        assertThrows(IllegalArgumentException.class,
                () -> new AssessmentSettings(weights, 1000, 100, .7, 25, 75, 75, 5, 0, 0, 0, true, false));
        assertThrows(IllegalArgumentException.class,
                () -> new AssessmentSettings(weights, 1000, 100, .7, 25, 50, 75, 5, 500, 10, 0, true, false));
        assertEquals(100, config(weights, 1000).weights().nods());
    }

    @Test
    void scoreBandsUseExactBoundariesAndDelayRecoveryBeyondHysteresis() {
        var settings = config(AssessmentSettings.defaults().weights(), 1000);
        var machine = new AssessmentStateMachine();
        assertEquals(AssessmentLevel.LOW, settings.band(24.999));
        assertEquals(AssessmentLevel.ELEVATED, settings.band(25));
        assertEquals(AssessmentLevel.HIGH, settings.band(50));
        assertEquals(AssessmentLevel.CRITICAL, settings.band(75));
        assertEquals(AssessmentLevel.LOW, machine.observe(0, 0, settings));
        assertEquals(AssessmentLevel.LOW, machine.observe(55, ms(100), settings));
        assertEquals(AssessmentLevel.HIGH, machine.observe(55, ms(200), settings));
        assertEquals(AssessmentLevel.HIGH, machine.observe(46, ms(300), settings));
        assertEquals(AssessmentLevel.HIGH, machine.observe(43, ms(400), settings));
        assertEquals(AssessmentLevel.HIGH, machine.observe(43, ms(699), settings));
        assertEquals(AssessmentLevel.ELEVATED, machine.observe(43, ms(700), settings));
        assertEquals(AssessmentLevel.ELEVATED, machine.observe(90, ms(800), settings));
        assertEquals(AssessmentLevel.CRITICAL, machine.observe(90, ms(900), settings));
        machine.reset();
        assertEquals(AssessmentLevel.COLLECTING_DATA, machine.observe(90, ms(1700), settings));
    }
}
