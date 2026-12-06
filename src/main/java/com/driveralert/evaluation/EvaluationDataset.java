package com.driveralert.evaluation;

import com.driveralert.analytics.SessionEvent;
import com.driveralert.storage.SessionSerializer;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;

public record EvaluationDataset(int schemaVersion, String name, Kind kind, Partition partition, String condition,
                                String recording, Double baselineEar, Map<SessionEvent.Type, Long> tolerancesMillis,
                                List<EventMatcher.Reference> expected) {
    public enum Kind { SYNTHETIC_OBSERVATIONS, SCRIPTED_RECORDING }
    public enum Partition { DEVELOPMENT, HOLDOUT }

    public EvaluationDataset {
        Objects.requireNonNull(kind);
        Objects.requireNonNull(partition);
        tolerancesMillis = Map.copyOf(tolerancesMillis);
        expected = List.copyOf(expected);
        if (schemaVersion != 1 || name == null || name.isBlank() || condition == null || condition.isBlank()
                || kind == Kind.SCRIPTED_RECORDING && (recording == null || recording.isBlank() || Path.of(recording).isAbsolute())
                || kind == Kind.SYNTHETIC_OBSERVATIONS && (recording != null || partition != Partition.DEVELOPMENT)
                || baselineEar != null && !(baselineEar > 0 && baselineEar <= 1)
                || tolerancesMillis.values().stream().anyMatch(value -> value < 0 || value > 30_000)) {
            throw new IllegalArgumentException("Invalid evaluation manifest.");
        }
        var ids = new HashSet<String>();
        for (var event : expected) {
            if (!ids.add(event.id()) || !tolerancesMillis.containsKey(event.type())) {
                throw new IllegalArgumentException("Reference IDs must be unique and every type requires a tolerance.");
            }
        }
    }

    public static EvaluationDataset load(Path manifest) throws IOException {
        try (var input = Files.newInputStream(manifest)) {
            return SessionSerializer.read(input, EvaluationDataset.class);
        }
    }

    public Path resolveRecording(Path manifest) throws IOException {
        Path base = manifest.toRealPath().getParent();
        Path path = base.resolve(recording).toRealPath();
        if (!path.startsWith(base) || !Files.isRegularFile(path)) {
            throw new IOException("Use a local recording inside the manifest directory.");
        }
        return path;
    }
}
