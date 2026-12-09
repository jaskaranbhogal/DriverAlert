package com.driveralert.storage;

import com.driveralert.calibration.CalibrationProfile;
import com.driveralert.detection.MouthCalibration.Thresholds;
import com.driveralert.model.Point2D;
import com.driveralert.model.PoseAngles;
import com.driveralert.model.VisionSettings.Provider;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.*;

class CalibrationStoreTest {
    private static final String AT = "2026-12-08T22:00:00Z";
    @TempDir Path directory;

    @Test
    void roundTripsPartialAndCompleteProfilesAndReset() throws IOException {
        var legacy = new CalibrationProfile(Provider.LEGACY, "Haar/LBF",
                new CalibrationProfile.Eye(.32, AT), null, null, null);
        var modern = new CalibrationProfile(Provider.MODERN, "YuNet/Face Mesh",
                new CalibrationProfile.Eye(.35, AT), new CalibrationProfile.Mouth(new Thresholds(.25, .40, .65), AT),
                new CalibrationProfile.Pose(new PoseAngles(1, 2, -3), AT),
                new CalibrationProfile.Gaze(new Point2D(.1, -.1), AT));
        var path = directory.resolve("calibrations.json");
        var store = new CalibrationStore(directory);
        assertTrue(store.load().isEmpty());
        var profiles = Map.of(Provider.LEGACY, legacy, Provider.MODERN, modern);
        store.save(profiles);
        assertEquals(profiles, new CalibrationStore(directory).load());
        String json = Files.readString(path);
        assertTrue(json.contains(AT));
        assertFalse(json.contains("landmarks"));
        assertThrows(IOException.class, () -> AtomicFiles.replaceAtomically(path, stream -> {
            stream.write(123);
            throw new IOException("write failed");
        }));
        assertEquals(json, Files.readString(path));
        try (var files = Files.list(directory)) {
            assertEquals(1, files.count());
        }
        store.save(Map.of());
        assertTrue(new CalibrationStore(directory).load().isEmpty());
    }

    @Test
    void rejectsCorruptionUnknownSchemaAndOutOfRangeMeasurements() throws IOException {
        var path = directory.resolve("calibrations.json");
        var store = new CalibrationStore(directory);
        for (String document : new String[] {"{", "null", "{\"schemaVersion\":2,\"profiles\":[]}",
                "{\"schemaVersion\":1,\"profiles\":[null]}",
                "{\"schemaVersion\":1,\"profiles\":[]} trailing", " ".repeat(17_000)}) {
            Files.writeString(path, document);
            assertThrows(IOException.class, store::load);
        }
        var profile = new CalibrationProfile(Provider.MODERN, "model",
                new CalibrationProfile.Eye(.55, AT), null, null, null);
        store.save(Map.of(Provider.MODERN, profile));
        var json = Files.readString(path);
        Files.writeString(path, json.replace("0.55", "1.5"));
        assertThrows(IOException.class, store::load);
        Files.writeString(path, json.replace(AT, "invalid timestamp"));
        assertThrows(IOException.class, store::load);
    }

    @Test
    void rejectsDuplicateAndAutomaticProviders() throws IOException {
        var path = directory.resolve("calibrations.json");
        String profile = """
                {"provider":"LEGACY","modelVersion":"model","eyes":null,"mouth":null,"pose":null,"gaze":null}
                """;
        var store = new CalibrationStore(directory);
        Files.writeString(path, "{\"schemaVersion\":1,\"profiles\":[" + profile + "," + profile + "]}");
        assertThrows(IOException.class, store::load);
        Files.writeString(path, "{\"schemaVersion\":1,\"profiles\":[" + profile.replace("LEGACY", "AUTO") + "]}");
        assertThrows(IOException.class, store::load);
    }
}
