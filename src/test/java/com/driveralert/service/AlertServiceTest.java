package com.driveralert.service;

import com.driveralert.assessment.AlertCoordinator.Signal;
import com.driveralert.model.DriverStatus;
import com.driveralert.model.EyeMetrics;
import com.driveralert.model.MonitoringResult;
import com.driveralert.model.MonitoringSettings;
import com.driveralert.ui.DashboardReadings;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import javax.sound.sampled.LineUnavailableException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static com.driveralert.model.DriverStatus.*;
import static org.junit.jupiter.api.Assertions.*;

class AlertServiceTest {
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final FakePlayback playback = new FakePlayback();
    private final AlertService alerts = new AlertService(playback, worker);

    @AfterEach
    void close() throws InterruptedException {
        alerts.close();
        assertTrue(worker.awaitTermination(2, TimeUnit.SECONDS));
    }

    @Test
    void startsOnlyForWarningAndDoesNotRestartOnRepeatedFramesOrVolumeChanges() throws Exception {
        update(EYES_CLOSED);
        update(CAUTION);
        assertTrue(playback.calls.isEmpty());
        update(DROWSINESS_WARNING);
        for (int i = 0; i < 50; i++) {
            alerts.update(DROWSINESS_WARNING, false, 0.65);
        }
        alerts.update(DROWSINESS_WARNING, false, 0.4);
        drain();
        assertEquals(List.of("open", "volume:0.65", "start", "volume:0.4"), playback.calls);
        update(MONITORING);
        assertEquals("stop", playback.calls.getLast());
    }

    @Test
    void muteAndUnmuteControlSoundWhileVisualWarningRemainsActive() throws Exception {
        alerts.update(DROWSINESS_WARNING, true, 0.65);
        drain();
        assertTrue(playback.calls.isEmpty());
        update(DROWSINESS_WARNING);
        alerts.update(DROWSINESS_WARNING, true, 0.65);
        drain();
        assertEquals("stop", playback.calls.getLast());
        update(DROWSINESS_WARNING);
        assertEquals("start", playback.calls.getLast());
        assertEquals(1, playback.calls.stream().filter("open"::equals).count());
    }

    @Test
    void unavailableTrackingAndInactiveSessionsStopAlarmAndPermitRestart() throws Exception {
        for (var clearingState : List.of(TRACKING_LOST, IDLE, ERROR, DriverStatus.CALIBRATING)) {
            update(DROWSINESS_WARNING);
            assertEquals("start", playback.calls.getLast());
            update(clearingState);
            assertEquals("stop", playback.calls.getLast());
        }
        assertEquals(1, playback.calls.stream().filter("open"::equals).count());
    }

    @Test
    void staleSnapshotStopsAlarmWithoutAnotherFrame() throws Exception {
        var settings = MonitoringSettings.defaults();
        var warning = new MonitoringResult(DROWSINESS_WARNING, new EyeMetrics(0.1, 0.1, true, 0),
                2100, 0, 1, 28, settings);
        var snapshot = new MonitoringService.Snapshot(MonitoringService.State.RUNNING, "Tracking", 68, 28,
                "", null, 0, warning);

        update(DashboardReadings.effectiveDetection(snapshot, 0).status());
        update(DashboardReadings.effectiveDetection(snapshot,
                TimeUnit.MILLISECONDS.toNanos(settings.maximumObservationGapMillis()) + 1).status());
        assertEquals("stop", playback.calls.getLast());
    }

    @Test
    void volumeIsClampedAndZeroIsSilent() throws Exception {
        alerts.update(DROWSINESS_WARNING, false, 4);
        drain();
        assertTrue(playback.calls.contains("volume:1.0"));
        alerts.update(DROWSINESS_WARNING, false, -1);
        drain();
        assertEquals("stop", playback.calls.getLast());
    }

    @Test
    void fixedVolumeDeviceStillSupportsAlarmAndMute() throws Exception {
        playback.adjustable = false;
        update(DROWSINESS_WARNING);
        assertEquals(AlertService.AudioStatus.FIXED_VOLUME, alerts.audioStatus());
        assertEquals(List.of("open", "start"), playback.calls);
        alerts.update(DROWSINESS_WARNING, true, 0.65);
        drain();
        assertEquals("stop", playback.calls.getLast());
    }

    @Test
    void unavailableDeviceIsNotReopenedOnSubsequentWarnings() throws Exception {
        playback.unavailable = true;
        update(DROWSINESS_WARNING);
        update(TRACKING_LOST);
        update(DROWSINESS_WARNING);
        assertEquals(AlertService.AudioStatus.UNAVAILABLE, alerts.audioStatus());
        assertEquals(List.of("open", "close"), playback.calls);
    }

    @Test
    void warningClearedWhileAudioOpensDoesNotStartPlayback() throws Exception {
        playback.openEntered = new CountDownLatch(1);
        playback.allowOpen = new CountDownLatch(1);
        alerts.update(DROWSINESS_WARNING, false, 0.65);
        try {
            assertTrue(playback.openEntered.await(2, TimeUnit.SECONDS));
            alerts.update(TRACKING_LOST, false, 0.65);
        } finally {
            playback.allowOpen.countDown();
        }
        drain();
        assertFalse(playback.calls.contains("start"));
    }

    @Test
    void closingReleasesPlaybackAndRejectsFutureWarningRequests() throws Exception {
        update(DROWSINESS_WARNING);
        close();
        alerts.update(DROWSINESS_WARNING, false, 1);
        assertEquals(List.of("open", "volume:0.65", "start", "close"), playback.calls);
    }

    @Test
    void combinedNotificationPlaysOnceAndDirectEarPreemptsWithoutOverlap() throws Exception {
        alerts.update(Signal.COMBINED, 1, false, .65);
        drain();
        assertEquals("combined", playback.calls.getLast());
        alerts.update(Signal.COMBINED, 1, false, .65);
        drain();
        assertEquals(1, playback.calls.stream().filter("combined"::equals).count());
        alerts.update(Signal.DIRECT_EAR, 1, false, .65);
        drain();
        int stop = playback.calls.indexOf("stop");
        int direct = playback.calls.indexOf("start");
        assertTrue(stop >= 0 && stop < direct);
        alerts.update(Signal.SILENT, 1, false, .65);
        drain();
        alerts.update(Signal.COMBINED, 1, false, .65);
        drain();
        assertEquals(1, playback.calls.stream().filter("combined"::equals).count());
        assertEquals("stop", playback.calls.getLast());
    }

    @Test
    void muteConsumesCombinedEpisodeAndShutdownReleasesPlayback() throws Exception {
        alerts.update(Signal.COMBINED, 1, true, .65);
        alerts.update(Signal.COMBINED, 1, false, .65);
        drain();
        assertTrue(playback.calls.isEmpty());
        alerts.update(Signal.COMBINED, 2, false, .65);
        drain();
        alerts.update(Signal.COMBINED, 2, true, .65);
        drain();
        assertEquals("stop", playback.calls.getLast());
        close();
        assertEquals("close", playback.calls.getLast());
    }

    private void update(DriverStatus status) throws Exception {
        alerts.update(status, false, 0.65);
        drain();
    }

    private void drain() throws Exception {
        worker.submit(() -> {}).get(2, TimeUnit.SECONDS);
    }

    private static final class FakePlayback implements AlertService.Playback {
        private final List<String> calls = new ArrayList<>();
        private boolean adjustable = true;
        private boolean unavailable;
        private CountDownLatch openEntered;
        private CountDownLatch allowOpen;

        @Override
        public boolean open() throws LineUnavailableException {
            calls.add("open");
            if (openEntered != null) {
                openEntered.countDown();
                try {
                    if (!allowOpen.await(2, TimeUnit.SECONDS)) {
                        throw new LineUnavailableException("test timeout");
                    }
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new LineUnavailableException("interrupted");
                }
            }
            if (unavailable) {
                throw new LineUnavailableException("no output");
            }
            return adjustable;
        }

        @Override public void setVolume(double level) { calls.add("volume:" + level); }
        @Override public void start() { calls.add("start"); }
        @Override public void startCombined() { calls.add("combined"); }
        @Override public void stop() { calls.add("stop"); }
        @Override public void close() { calls.add("close"); }
    }
}
