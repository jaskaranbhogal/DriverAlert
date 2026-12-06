package com.driveralert.evaluation;

import com.driveralert.analytics.SessionRecord;
import com.driveralert.model.DetectionProfile;
import com.driveralert.model.DistractionReading.PhoneState;
import com.driveralert.model.GazeReading.Direction;
import com.driveralert.storage.AppData;
import com.driveralert.storage.AtomicFiles;
import com.driveralert.storage.SessionSerializer;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

final class DistractionEvaluation {
    private DistractionEvaluation() {}

    public enum Fixture { GENERATED_VIDEO, CONSENTED_STATIONARY_RECORDING }

    public record Span(long startMillis, long endMillis, Direction gaze, Boolean phoneVisible) {
        public Span {
            if (startMillis < 0 || endMillis <= startMillis || gaze == null && phoneVisible == null) {
                throw new IllegalArgumentException("Each annotation needs a valid interval and at least one label.");
            }
        }
    }

    public record Manifest(Fixture fixture, String condition, String recording, List<Span> annotations) {
        public Manifest {
            java.util.Objects.requireNonNull(fixture);
            if (condition == null || condition.isBlank() || recording == null || Path.of(recording).isAbsolute()) {
                throw new IllegalArgumentException("Use a local recording path and a named condition.");
            }
            annotations = List.copyOf(annotations);
            long end = -1;
            for (var span : annotations) {
                if (span.startMillis() < end) throw new IllegalArgumentException("Annotations must be sorted and nonoverlapping.");
                end = span.endMillis();
            }
        }
    }

    public record Counts(int matching, int differing, int unavailable) {
        Counts observe(Object measured, Object expected) {
            if (measured == null) return new Counts(matching, differing, unavailable + 1);
            if (measured.equals(expected)) return new Counts(matching + 1, differing, unavailable);
            return new Counts(matching, differing + 1, unavailable);
        }
    }

    public record Report(Fixture fixture, String condition, String provider, Counts gaze,
                         Counts phone, Integer warnings, Integer phoneRelatedEvents) {}

    static void command(String[] args) throws IOException, InterruptedException {
        if (args.length != 3) throw new IllegalArgumentException("Usage: distraction-annotations MANIFEST OUTPUT_JSON");
        Path source = Path.of(args[1]).toRealPath();
        Manifest manifest;
        try (var stream = Files.newInputStream(source)) {
            manifest = SessionSerializer.read(stream, Manifest.class);
        }
        Path video = source.getParent().resolve(manifest.recording()).toRealPath();
        if (!video.startsWith(source.getParent()) || !Files.isRegularFile(video)) {
            throw new IOException("Use a recording within the manifest directory.");
        }
        var result = VideoAnalysis.run(video, AppData.modelDirectory(), EvaluationRunner.configuration(DetectionProfile.defaults()),
                false, null);
        AtomicFiles.write(Path.of(args[2]), true, out -> SessionSerializer.write(out, compare(manifest, result)));
    }

    static Report compare(Manifest manifest, SessionRecord result) {
        var gaze = new Counts(0, 0, 0);
        var phone = new Counts(0, 0, 0);
        int index = 0;
        for (var sample : result.samples()) {
            while (index < manifest.annotations().size()
                    && sample.timeMillis() >= manifest.annotations().get(index).endMillis()) index++;
            if (index == manifest.annotations().size()) break;
            var label = manifest.annotations().get(index);
            if (sample.timeMillis() < label.startMillis()) continue;
            var observation = sample.distraction();
            if (label.gaze() != null) {
                var measured = observation == null ? null : observation.gaze();
                gaze = gaze.observe(measured == Direction.UNAVAILABLE && label.gaze() != Direction.UNAVAILABLE
                        ? null : measured, label.gaze());
            }
            if (label.phoneVisible() != null) {
                var measured = observation == null ? PhoneState.UNAVAILABLE : observation.phone();
                phone = phone.observe(measured == PhoneState.UNAVAILABLE ? null : measured != PhoneState.ABSENT, label.phoneVisible());
            }
        }
        var summary = result.distraction();
        return new Report(manifest.fixture(), manifest.condition(), summary == null ? null : summary.provider(),
                gaze, phone, summary == null ? null : summary.warnings(), summary == null ? null : summary.relatedEvents());
    }
}
