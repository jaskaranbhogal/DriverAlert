package com.driveralert.storage;

import com.driveralert.analytics.SessionHistoryService;
import com.driveralert.analytics.SessionRecord;
import com.driveralert.analytics.SessionTimeline;
import com.driveralert.capture.InputSource;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static com.driveralert.analytics.SessionTimelineTest.defaults;
import static com.driveralert.analytics.SessionTimelineTest.summary;
import static org.junit.jupiter.api.Assertions.*;

class JsonSessionRepositoryTest {
    @TempDir Path temporary;

    @Test
    void savesAndLoadsAcrossRestartWithoutPrivateFieldsOrInvalidNumbers() throws IOException {
        var record = record();
        var destination = temporary.resolve("sessions");
        var first = new JsonSessionRepository(destination);
        first.save(record);
        first.save(record);
        var restarted = new JsonSessionRepository(destination);
        assertEquals(record, restarted.load().sessions().getFirst());
        var json = Files.readString(destination.resolve(record.id() + ".json"));
        assertFalse(json.contains("NaN"));
        assertFalse(json.contains("landmarks"));
        assertFalse(json.contains("audioRecording"));
        assertFalse(json.contains("videoPath"));
        assertTrue(json.contains("\"averageFps\" : null"));
        restarted.delete(record.id());
        assertTrue(first.load().sessions().isEmpty());
    }

    @Test
    void detectsSchemaCorruptionInvalidValuesAndIdCollisions() throws IOException {
        var record = record();
        var repository = new JsonSessionRepository(temporary);
        repository.save(record);
        String json = SessionSerializer.json(record);
        Files.writeString(temporary.resolve(UUID.randomUUID() + ".json"), "{");
        Files.writeString(temporary.resolve(UUID.randomUUID() + ".json"), json.replace("\"schemaVersion\":" + SessionRecord.SCHEMA_VERSION, "\"schemaVersion\":99"));
        Files.writeString(temporary.resolve(UUID.randomUUID() + ".json"), json.replace("\"blinks\":0", "\"blinks\":-1"));
        Files.writeString(temporary.resolve("unrelated.json"), "preserve");
        var collision = new SessionRecord(record.schemaVersion(), record.applicationVersion(), record.id(), record.startedAt(),
                SessionRecord.Completion.STOPPED, record.summary(), record.initialConfiguration(), record.finalConfiguration(),
                record.events(), record.samples(), 0, 0, record.sampleIntervalMillis(), record.averageContributionPoints());
        assertThrows(IOException.class, () -> repository.save(collision));
        var history = repository.load();
        assertEquals(1, history.sessions().size());
        assertEquals(3, history.unreadableFiles());
        assertEquals(4, repository.clear());
        assertTrue(Files.exists(temporary.resolve("unrelated.json")));
    }

    @Test
    void migratesPreviouslySavedVersionOneWithoutInventingVisionMeasurements() throws IOException {
        var old = record();
        var current = (com.fasterxml.jackson.databind.node.ObjectNode) SessionSerializer.tree(old);
        current.put("schemaVersion", 1);
        current.remove("distraction");
        var samples = (com.fasterxml.jackson.databind.node.ArrayNode) current.get("samples");
        var point = (com.fasterxml.jackson.databind.node.ObjectNode) SessionSerializer.tree(
                new com.driveralert.analytics.SessionSample(0, 10.0, .2, .3, null,
                        null, null, null, true, 0, 0, 0, 0));
        point.remove("distraction");
        samples.add(point);
        var file = Files.writeString(temporary.resolve(old.id() + ".json"), current.toString());
        var loaded = SessionSerializer.read(file);
        assertEquals(SessionRecord.SCHEMA_VERSION, loaded.schemaVersion());
        assertEquals(10.0, loaded.samples().getFirst().fatigueScore());
        assertNull(loaded.samples().getFirst().distraction());
        assertNull(loaded.distraction());
    }

    @Test
    void migratesPreviouslySavedVersionTwoMouthThresholds() throws IOException {
        var old = record();
        var document = (com.fasterxml.jackson.databind.node.ObjectNode) SessionSerializer.tree(old);
        document.put("schemaVersion", 2);
        for (String key : new String[] {"initialConfiguration", "finalConfiguration"}) {
            var fatigue = (com.fasterxml.jackson.databind.node.ObjectNode) document.get(key).get("fatigue");
            fatigue.remove("wideMouthThreshold");
        }
        var file = Files.writeString(temporary.resolve(old.id() + ".json"), document.toString());
        var loaded = SessionSerializer.read(file);
        assertEquals(old.initialConfiguration().fatigue(), loaded.initialConfiguration().fatigue());
        assertEquals(old.finalConfiguration().fatigue(), loaded.finalConfiguration().fatigue());
    }

    @Test
    void failedAtomicWritePreservesDestinationAndCleansTemporaryFile() throws IOException {
        var file = Files.writeString(temporary.resolve("result.csv"), "previous");
        assertThrows(IOException.class, () -> AtomicFiles.write(file, true, output -> {
            output.write(42);
            throw new IOException("fixture failure");
        }));
        assertEquals("previous", Files.readString(file));
        try (var children = Files.list(temporary)) {
            assertEquals(1, children.count());
        }
    }

    @Test
    void explicitOptInIsRetainedAndDisabledByDefault() {
        var destination = temporary.resolve("sessions");
        var repository = new JsonSessionRepository(destination);
        var preference = temporary.resolve("auto-save");
        var record = record();
        try (var service = new SessionHistoryService(repository, preference)) {
            assertFalse(service.initialize().join());
            service.saveAutomatically(record).join();
            assertFalse(Files.exists(destination));
            assertTrue(service.setAutomatic(true).join());
        }
        try (var restarted = new SessionHistoryService(repository, preference)) {
            assertTrue(restarted.initialize().join());
            restarted.saveAutomatically(record).join();
            assertEquals(1, restarted.load().join().sessions().size());
            assertFalse(restarted.setAutomatic(false).join());
        }
    }

    private static SessionRecord record() {
        return new SessionTimeline(InputSource.Type.VIDEO, 0, defaults())
                .finish(summary(1000), SessionRecord.Completion.END_OF_VIDEO);
    }
}
