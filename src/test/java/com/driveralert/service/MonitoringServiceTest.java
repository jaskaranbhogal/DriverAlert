package com.driveralert.service;

import com.driveralert.capture.InputSource;
import com.driveralert.model.DriverStatus;
import com.driveralert.model.EyeMetrics;
import com.driveralert.model.FatigueSettings;
import com.driveralert.model.MonitoringResult;
import com.driveralert.model.MonitoringSettings;
import com.driveralert.service.MonitoringService.Snapshot;
import com.driveralert.service.MonitoringService.State;
import com.driveralert.vision.LandmarkDetector.Landmark;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

@Timeout(10)
class MonitoringServiceTest {
    @Test
    void idleNotificationFollowsCompletionRecordDelivery() throws Exception {
        var running = new CountDownLatch(1);
        var recorded = new AtomicInteger();
        try (var service = new MonitoringService((stopping, publish) -> {
            running.countDown();
            new CountDownLatch(1).await();
        })) {
            service.onCompletion(record -> recorded.incrementAndGet());
            assertTrue(service.start());
            assertTrue(running.await(3, TimeUnit.SECONDS));
            var idle = service.whenIdle();
            assertFalse(idle.isDone());
            service.close();
            idle.get(3, TimeUnit.SECONDS);
            assertEquals(1, recorded.get());
            assertNotNull(service.completedRecord());
            assertEquals(State.IDLE, service.latest().state());
        }
    }

    @Test
    void stopBlocksRestartAndDiscardsFramesUntilWorkerCleanupFinishes() throws InterruptedException {
        var firstFrame = new CountDownLatch(1);
        var cleaningUp = new CountDownLatch(1);
        var releaseCleanup = new Semaphore(0);
        var restarted = new CountDownLatch(1);
        var sessions = new AtomicInteger();

        try (var service = new MonitoringService((stopping, publish) -> {
            if (sessions.incrementAndGet() == 2) {
                restarted.countDown();
                return;
            }
            publish.accept(frameAt(System.nanoTime()));
            firstFrame.countDown();
            try {
                new CountDownLatch(1).await();
            } finally {
                publish.accept(frameAt(System.nanoTime()));
                cleaningUp.countDown();
                releaseCleanup.acquireUninterruptibly();
            }
        })) {
            try {
                assertTrue(service.start());
                assertTrue(firstFrame.await(3, TimeUnit.SECONDS));
                assertEquals(State.RUNNING, service.latest().state());
                assertEquals(2, service.latest().detection().blinkCount());
                assertFalse(service.start());
                assertFalse(service.selectSource(InputSource.video(Path.of("fixture.mp4"))));

                service.stop();
                assertTrue(cleaningUp.await(3, TimeUnit.SECONDS));
                assertEquals(State.STOPPING, service.latest().state());
                assertEquals(DriverStatus.IDLE, service.latest().detection().status());
                assertEquals(0, service.latest().detection().blinkCount());
                assertNull(service.latest().preview());
                assertFalse(service.start());
            } finally {
                releaseCleanup.release();
            }

            awaitState(service, State.IDLE);
            assertTrue(service.start());
            assertTrue(restarted.await(3, TimeUnit.SECONDS));
            awaitState(service, State.IDLE);
        }
    }

    @Test
    void missingModelsFailBeforeOpeningTheCamera(@TempDir Path directory) throws InterruptedException {
        try (var service = new MonitoringService(directory)) {
            assertTrue(service.start());
            awaitState(service, State.FAILED);
            assertEquals(DriverStatus.ERROR, service.latest().detection().status());
            assertFalse(service.latest().detection().eyeMetrics().trackingValid());
            assertTrue(service.latest().error().contains("./scripts/download-models.sh"));
        }
    }

    @Test
    void framesBecomeStaleAtTheConfiguredDeadline() {
        Snapshot frame = frameAt(100);
        long deadline = 100 + Duration.ofSeconds(3).toNanos();

        assertFalse(frame.isStale(deadline - 1));
        assertTrue(frame.isStale(deadline));
    }

    @Test
    void closingTheServicePreventsNewSessions() {
        var service = new MonitoringService((stopping, publish) -> fail("Closed service started a worker"));
        service.close();
        assertFalse(service.start());
    }

    @Test
    void expiresEarAndWarningBeforePreviewStaleness() {
        Snapshot frame = frameAt(-100);
        long deadline = -100 + Duration.ofMillis(250).toNanos();
        assertEquals(DriverStatus.DROWSINESS_WARNING, frame.detectionAt(deadline).status());
        assertFalse(frame.isStale(deadline + 1));
        var expired = frame.detectionAt(deadline + 1);
        assertEquals(DriverStatus.TRACKING_LOST, expired.status());
        assertFalse(expired.eyeMetrics().trackingValid());
        assertEquals(0, expired.eyeClosureMillis());
        assertEquals(2, expired.blinkCount());
        assertEquals(1, expired.warningCount());
    }

    @Test
    void mapsLandmarkIndicesToTheSubjectsEyesAndHandlesMissingLandmarks() {
        var points = new ArrayList<>(Collections.nCopies(68, new Landmark(0, 0)));
        putEye(points, 36, 1);
        putEye(points, 42, 2);

        var metrics = MonitoringService.measureEyes(points, 99);
        assertTrue(metrics.trackingValid());
        assertEquals(0.4, metrics.leftEAR(), 1e-12);
        assertEquals(0.2, metrics.rightEAR(), 1e-12);
        assertEquals(99, metrics.timestampNanos());
        assertFalse(MonitoringService.measureEyes(List.of(), 100).trackingValid());
        points.set(42, null);
        assertFalse(MonitoringService.measureEyes(points, 101).trackingValid());
    }

    @Test
    void legacySnapshotConstructorSuppliesAnUnavailableDetectionResult() {
        var frame = new Snapshot(State.RUNNING, "One face", 68, 20, "", null, 100);
        assertEquals(DriverStatus.TRACKING_LOST, frame.detection().status());
        assertEquals(20, frame.detection().framesPerSecond());
    }

    @Test
    void lifecycleSnapshotsUseConfiguredSettings() {
        var settings = new MonitoringSettings(0.22, 0.25, 60, 500, 1_000, 2_000, 200);
        try (var service = new MonitoringService(Path.of("models"), settings)) {
            assertEquals(settings, service.latest().detection().settings());
        }
    }

    @Test
    void changingOnlyFatigueSettingsPreservesThePublishedWarning() throws InterruptedException {
        var published = new CountDownLatch(1);
        try (var service = new MonitoringService((stopping, publish) -> {
            publish.accept(frameAt(System.nanoTime()));
            published.countDown();
            new CountDownLatch(1).await();
        })) {
            assertTrue(service.start());
            assertTrue(published.await(3, TimeUnit.SECONDS));
            var settings = new FatigueSettings(.60, .35, 1500, 60_000, 10_000, .70);
            service.configure(service.latest().profile(), settings);
            var result = service.latest().detection();
            assertEquals(DriverStatus.DROWSINESS_WARNING, result.status());
            assertEquals(2000, result.eyeClosureMillis());
            assertEquals(settings, result.fatigue().settings());
        }
    }

    @Test
    void videoCompletionPublishesSummaryAndAllowsSwitchingAndReplay() throws InterruptedException {
        var entered = new Semaphore(0);
        var finish = new Semaphore(0);
        try (var service = new MonitoringService((stopping, publish) -> {
            entered.release();
            finish.acquire();
        })) {
            var video = InputSource.video(Path.of("fixture.mp4"));
            assertTrue(service.selectSource(video));
            assertTrue(service.start());
            assertTrue(entered.tryAcquire(3, TimeUnit.SECONDS));
            assertFalse(service.calibrate());
            assertFalse(service.selectSource(InputSource.webcam()));
            finish.release();

            awaitState(service, State.COMPLETED);
            var prior = service.completedSummary();
            assertNotNull(prior);
            assertEquals(InputSource.Type.VIDEO, prior.source());
            assertEquals(DriverStatus.IDLE, service.latest().detection().status());
            assertNull(service.latest().preview());
            assertTrue(service.start());
            assertTrue(entered.tryAcquire(3, TimeUnit.SECONDS));
            assertSame(prior, service.completedSummary());
            finish.release();
            awaitState(service, State.COMPLETED);

            assertTrue(service.selectSource(InputSource.webcam()));
            assertEquals(State.IDLE, service.latest().state());
            assertEquals(InputSource.Type.WEBCAM, service.latest().source().type());
        }
    }

    private static void putEye(List<Landmark> points, int index, float halfOpening) {
        var eye = List.of(new Landmark(0, 0), new Landmark(3, halfOpening), new Landmark(7, halfOpening),
                new Landmark(10, 0), new Landmark(7, -halfOpening), new Landmark(3, -halfOpening));
        for (int i = 0; i < eye.size(); i++) {
            points.set(index + i, eye.get(i));
        }
    }

    private static Snapshot frameAt(long timestamp) {
        var detection = new MonitoringResult(DriverStatus.DROWSINESS_WARNING,
                new EyeMetrics(0.1, 0.1, true, timestamp), 2_000, 2, 1, 20, MonitoringSettings.defaults());
        return new Snapshot(State.RUNNING, "One face", 68, 20, "", null, timestamp, detection);
    }

    private static void awaitState(MonitoringService service, State expected) throws InterruptedException {
        long start = System.nanoTime();
        while (service.latest().state() != expected
                && System.nanoTime() - start < Duration.ofSeconds(3).toNanos()) {
            Thread.sleep(5);
        }
        assertEquals(expected, service.latest().state());
    }
}
