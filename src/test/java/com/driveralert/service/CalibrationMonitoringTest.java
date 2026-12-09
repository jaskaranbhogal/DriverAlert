package com.driveralert.service;

import com.driveralert.analytics.SessionEvent.Type;
import com.driveralert.assessment.AlertCoordinator;
import com.driveralert.calibration.CalibrationProfile;
import com.driveralert.calibration.CalibrationProfile.Step;
import com.driveralert.calibration.CalibrationWizard.State;
import com.driveralert.capture.FrameSource.FrameTime;
import com.driveralert.capture.InputSource;
import com.driveralert.detection.MouthCalibration.Thresholds;
import com.driveralert.model.AssessmentLevel;
import com.driveralert.model.DetectionProfile;
import com.driveralert.model.DriverStatus;
import com.driveralert.model.EyeMetrics;
import com.driveralert.model.GazeReading;
import com.driveralert.model.HeadPoseEstimate;
import com.driveralert.model.Point2D;
import com.driveralert.model.PoseAngles;
import com.driveralert.model.VisionSettings.Provider;
import com.driveralert.model.VisionStatus;
import com.driveralert.storage.CalibrationStore;
import com.driveralert.vision.LegacyVisionProvider;
import com.driveralert.vision.ModernVisionProvider;
import com.driveralert.vision.PhoneDetection;
import com.driveralert.vision.PhoneSampling.Sample;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.Predicate;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.*;

@Timeout(10)
class CalibrationMonitoringTest {
    private static final String AT = "2026-12-08T22:00:00Z";
    private static final PoseAngles NEUTRAL = new PoseAngles(4, 5, 0);
    private static final Point2D FORWARD = new Point2D(.05, .03);
    private static final VisionStatus MODERN = vision(Provider.MODERN, ModernVisionProvider.MODEL_VERSION);
    private static final VisionStatus LEGACY = vision(Provider.LEGACY, LegacyVisionProvider.MODEL_VERSION);
    private static final Sample PHONE = new Sample(true, true, List.of(new PhoneDetection(0, 0, 1, 1, .99)), 0);
    @TempDir Path directory;
    private long time = System.nanoTime();

    @Test
    void collectsAndSavesEyesThenAppliesThemOnApplicationRestart() throws Exception {
        var store = new CalibrationStore(directory);
        try (var service = monitoring()) {
            assertTrue(service.start());
            safeFrame(service, MODERN);
            assertTrue(service.startCalibration(Step.EYES));
            service.captureCalibration();
            for (int i = 0; i < 51; i++) safeFrame(service, MODERN);
            assertEquals(State.SUCCEEDED, service.calibrationStatus().state());
            assertEquals(DriverStatus.CALIBRATING, service.latest().detection().status());
            service.nextCalibration();
            safeFrame(service, MODERN);
            assertEquals(State.COMPLETE, service.calibrationStatus().state());
            assertEquals(DriverStatus.MONITORING, service.latest().detection().status());
            awaitProfile(store, profiles -> profiles.containsKey(Provider.MODERN));
            stop(service);
            assertEquals(1, service.completedRecord().events().stream().filter(e -> e.type() == Type.EAR_CALIBRATION).count());
        }

        try (var restarted = monitoring()) {
            assertTrue(restarted.start());
            safeFrame(restarted, MODERN);
            assertEquals(DetectionProfile.Mode.CALIBRATED, restarted.latest().profile().mode());
            assertEquals(.36, restarted.latest().profile().baselineEar(), 1e-9);
            stop(restarted);
            assertEquals(.36, restarted.completedRecord().initialConfiguration().eyes().baselineEar(), 1e-9);
            assertTrue(restarted.completedRecord().events().stream().noneMatch(e -> e.type() == Type.EAR_CALIBRATION));
        }
    }

    @Test
    void guidedRunPersistsAfterEachAcceptedMeasurementAndRecordsCalibrationEvents() throws Exception {
        var store = new CalibrationStore(directory);
        try (var service = monitoring()) {
            assertTrue(service.start());
            safeFrame(service, MODERN);
            assertTrue(service.startCalibration(null));
            service.captureCalibration();
            for (int i = 0; i < 51; i++) safeFrame(service, MODERN);
            awaitProfile(store, profiles -> profiles.containsKey(Provider.MODERN));
            service.nextCalibration();

            for (double mar : new double[] {.10, .40, .75}) {
                service.captureCalibration();
                for (int i = 0; i < 9; i++) {
                    frame(service, MODERN, .36, mar, NEUTRAL, FORWARD, Sample.unavailable());
                }
            }
            assertEquals(State.SUCCEEDED, service.calibrationStatus().state());
            service.nextCalibration();

            service.captureCalibration();
            for (int i = 0; i < 51; i++) safeFrame(service, MODERN);
            assertEquals(State.SUCCEEDED, service.calibrationStatus().state());
            service.nextCalibration();

            service.captureCalibration();
            for (int i = 0; i < 21; i++) safeFrame(service, MODERN);
            assertEquals(State.SUCCEEDED, service.calibrationStatus().state());
            awaitProfile(store, profiles -> profiles.get(Provider.MODERN).has(Step.GAZE));
            service.nextCalibration();
            safeFrame(service, MODERN);
            assertEquals(4, service.calibrationStatus().outcomes().size());
            assertEquals(DriverStatus.MONITORING, service.latest().detection().status());
            stop(service);

            var types = service.completedRecord().events().stream().map(event -> event.type()).toList();
            assertTrue(types.containsAll(List.of(Type.EAR_CALIBRATION, Type.POSE_CALIBRATION, Type.GAZE_CALIBRATION)));
            assertTrue(service.completedRecord().finalConfiguration().fatigue().mouthOpenThreshold() < .45);
        }
    }

    @Test
    void actualProviderAndModelControlAllBaselinesAndVideoUsesDefaults() throws Exception {
        new CalibrationStore(directory).save(Map.of(Provider.MODERN, completeModern(),
                Provider.LEGACY, new CalibrationProfile(Provider.LEGACY, "older legacy models",
                        new CalibrationProfile.Eye(.52, AT), null, null, null)));
        try (var service = monitoring()) {
            assertTrue(service.start());
            safeFrame(service, LEGACY);
            assertNull(service.compatibleCalibration());
            assertEquals(DetectionProfile.Mode.DEFAULT, service.latest().profile().mode());
            assertTrue(service.latest().pose().calibration().neutral().isEmpty());
            assertEquals(GazeReading.CalibrationState.DEFAULT, service.latest().distraction().gaze().calibration().state());
            stop(service);

            assertTrue(service.start());
            safeFrame(service, MODERN);
            assertEquals(.38, service.latest().profile().baselineEar(), 1e-9);
            assertEquals(.42, service.latest().detection().fatigue().settings().mouthOpenThreshold(), 1e-9);
            assertEquals(NEUTRAL, service.latest().pose().calibration().neutral().orElseThrow());
            assertEquals(FORWARD.x(), service.latest().distraction().gaze().calibration().neutralX());
            stop(service);
            assertTrue(service.completedRecord().events().stream().noneMatch(e ->
                    e.type() == Type.POSE_CALIBRATION || e.type() == Type.GAZE_CALIBRATION));

            assertTrue(service.selectSource(InputSource.video(Path.of("evaluation.mp4"))));
            assertTrue(service.start());
            safeFrame(service, MODERN);
            assertFalse(service.startCalibration(null));
            assertEquals(DetectionProfile.Mode.DEFAULT, service.latest().profile().mode());
            assertEquals(.45, service.latest().detection().fatigue().settings().mouthOpenThreshold(), 1e-9);
            assertTrue(service.latest().pose().calibration().neutral().isEmpty());
            assertEquals(GazeReading.CalibrationState.DEFAULT, service.latest().distraction().gaze().calibration().state());
            stop(service);
        }
    }

    @Test
    void individualAndGlobalResetPersistAndClearAppliedBaselines() throws Exception {
        var store = new CalibrationStore(directory);
        store.save(Map.of(Provider.MODERN, completeModern(), Provider.LEGACY,
                new CalibrationProfile(Provider.LEGACY, LegacyVisionProvider.MODEL_VERSION,
                        new CalibrationProfile.Eye(.40, AT), null, null, null)));
        try (var service = monitoring()) {
            assertTrue(service.start());
            safeFrame(service, MODERN);
            service.resetCalibration(Step.POSE);
            safeFrame(service, MODERN);
            assertTrue(service.latest().pose().calibration().neutral().isEmpty());
            assertEquals(.38, service.latest().profile().baselineEar(), 1e-9);
            awaitProfile(store, profiles -> !profiles.get(Provider.MODERN).has(Step.POSE));
            service.resetAllCalibrations();
            safeFrame(service, MODERN);
            assertEquals(DetectionProfile.Mode.DEFAULT, service.latest().profile().mode());
            assertEquals(.45, service.latest().detection().fatigue().settings().mouthOpenThreshold(), 1e-9);
            assertEquals(GazeReading.CalibrationState.DEFAULT, service.latest().distraction().gaze().calibration().state());
            awaitProfile(store, Map::isEmpty);
            stop(service);
        }
        try (var service = monitoring()) {
            assertFalse(service.hasStoredCalibrations());
        }
    }

    @Test
    void suppressesAllEventChannelsWhilePreviewFramesContinueAndResumesAfterCancellation() throws Exception {
        try (var service = monitoring()) {
            assertTrue(service.start());
            safeFrame(service, MODERN);
            assertTrue(service.startCalibration(null));
            assertFalse(service.startCalibration(Step.POSE));
            service.skipCalibration();
            service.captureCalibration();
            long first = service.latest().timestampNanos();
            for (int i = 0; i < 70; i++) {
                frame(service, MODERN, .07, .80, new PoseAngles(32, 38, 0), new Point2D(.48, .45), PHONE);
            }
            var paused = service.latest();
            assertTrue(paused.timestampNanos() > first);
            assertEquals(DriverStatus.CALIBRATING, paused.detection().status());
            assertEquals(AssessmentLevel.CALIBRATING, paused.assessment().level());
            assertEquals(AlertCoordinator.Signal.SILENT,
                    AlertCoordinator.signal(paused.detection().status(), paused.assessment(), paused.distraction(), true));
            assertEquals(0, paused.detection().warningCount());
            assertEquals(0, paused.detection().fatigue().mouth().potentialYawns());
            assertEquals(0, paused.distraction().phoneEvents());
            assertEquals(0, paused.pose().sustainedEvents());

            service.cancelCalibration();
            assertEquals(State.CANCELED, service.calibrationStatus().state());
            safeFrame(service, MODERN);
            assertEquals(DriverStatus.MONITORING, service.latest().detection().status());
            assertEquals(0, service.latest().detection().blinkCount());
            assertEquals(0, service.latest().detection().fatigue().mouth().potentialYawns());
            stop(service);
            var blocked = EnumSet.of(Type.BLINK, Type.EXTENDED_CLOSURE, Type.EAR_CAUTION, Type.EAR_WARNING,
                    Type.YAWN, Type.HEAD_NOD, Type.SUSTAINED_ORIENTATION, Type.COMBINED_NOTIFICATION, Type.GAZE_AWAY,
                    Type.GAZE_DOWN, Type.DISTRACTION_ORIENTATION, Type.SUSTAINED_PHONE, Type.PHONE_RELATED,
                    Type.DISTRACTION_WARNING, Type.TRACKING_LOST, Type.TRACKING_RECOVERED);
            assertTrue(service.completedRecord().events().stream().noneMatch(e -> blocked.contains(e.type())));
            assertFalse(service.completedSummary().estimatedMediaTiming());
        }
    }

    @Test
    void stoppingCancelsAnActiveWizardAndCorruptDataFallsBackSafely() throws Exception {
        Files.writeString(directory.resolve("calibrations.json"), "{broken");
        try (var service = monitoring()) {
            assertFalse(service.calibrationStorageMessage().isBlank());
            assertTrue(service.start());
            safeFrame(service, MODERN);
            assertEquals(DetectionProfile.Mode.DEFAULT, service.latest().profile().mode());
            assertTrue(service.startCalibration(null));
            service.captureCalibration();
            stop(service);
            assertEquals(State.CANCELED, service.calibrationStatus().state());
            assertEquals(MonitoringService.State.IDLE, service.latest().state());
            assertNull(service.compatibleCalibration());
            service.resetAllCalibrations();
            awaitProfile(new CalibrationStore(directory), Map::isEmpty);
        }
    }

    private MonitoringService monitoring() {
        return new MonitoringService((stopping, publish) -> new CountDownLatch(1).await(), directory);
    }

    private void safeFrame(MonitoringService service, VisionStatus vision) {
        frame(service, vision, .36, .10, NEUTRAL, FORWARD, Sample.unavailable());
    }

    private void frame(MonitoringService service, VisionStatus vision, double ear, double mar, PoseAngles pose,
                       Point2D iris, Sample phone) {
        time += 100_000_000;
        var features = new VisionStatus.Features(true, true, true, .95, true, iris != null, mar, .95, .95, "");
        var frameVision = new VisionStatus(vision.active(), vision.version(), "", true, true, true, .95, 0, 0, features);
        service.publishFrame(new EyeMetrics(ear, ear, true, time), mar, new HeadPoseEstimate(pose, .02, null),
                "Tracked", 68, 10, "", null, new FrameTime(time, time, true), time, frameVision, phone, iris, false);
    }

    private static CalibrationProfile completeModern() {
        return new CalibrationProfile(Provider.MODERN, ModernVisionProvider.MODEL_VERSION,
                new CalibrationProfile.Eye(.38, AT), new CalibrationProfile.Mouth(new Thresholds(.24, .42, .65), AT),
                new CalibrationProfile.Pose(NEUTRAL, AT), new CalibrationProfile.Gaze(FORWARD, AT));
    }

    private static VisionStatus vision(Provider provider, String version) {
        return new VisionStatus(provider, version, "", true, true, true, .95, 0, 0);
    }

    private static void stop(MonitoringService service) throws Exception {
        service.stop();
        service.whenIdle().get(2, TimeUnit.SECONDS);
    }

    private static void awaitProfile(CalibrationStore store, Predicate<Map<Provider, CalibrationProfile>> predicate)
            throws IOException, InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(2);
        while (System.nanoTime() < deadline) {
            try {
                if (predicate.test(store.load())) return;
            } catch (IOException e) {
                // A deliberately corrupted input may remain until the atomic replacement publishes.
            }
            Thread.sleep(10);
        }
        fail("Calibration was not persisted");
    }
}
