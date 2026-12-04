package com.driveralert.service;

import com.driveralert.service.MonitoringService.Snapshot;
import com.driveralert.service.MonitoringService.State;
import java.nio.file.Path;
import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

@Timeout(10)
class MonitoringServiceTest {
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
                assertFalse(service.start());

                service.stop();
                assertTrue(cleaningUp.await(3, TimeUnit.SECONDS));
                assertEquals(State.STOPPING, service.latest().state());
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

    private static Snapshot frameAt(long timestamp) {
        return new Snapshot(State.RUNNING, "One face", 68, 20, "", null, timestamp);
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
