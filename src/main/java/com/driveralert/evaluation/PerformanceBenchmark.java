package com.driveralert.evaluation;

import com.driveralert.analytics.SessionRecord;
import com.driveralert.model.DetectionProfile;
import com.driveralert.service.MonitoringService.FramePerformance;
import com.driveralert.storage.AppData;
import com.driveralert.storage.AtomicFiles;
import com.driveralert.storage.SessionSerializer;
import com.driveralert.util.AppVersion;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.ToLongFunction;
import org.bytedeco.javacpp.Pointer;

public final class PerformanceBenchmark {
    public enum Phase {
        PROCESSING(FramePerformance::processingNanos), FACE(FramePerformance::faceNanos),
        LANDMARKS(FramePerformance::landmarkNanos), POSE(FramePerformance::poseNanos),
        ASSESSMENT(FramePerformance::assessmentNanos), PREVIEW(FramePerformance::imageNanos);

        final ToLongFunction<FramePerformance> duration;
        Phase(ToLongFunction<FramePerformance> duration) { this.duration = duration; }
    }

    public record Timing(int measuredFrames, Double meanMillis, Double medianMillis, Double p95Millis) {}
    public record Environment(String hardwareLabel, String operatingSystem, String architecture, String javaVersion,
                              int logicalProcessors, long maximumHeapBytes) {}
    public record Results(int schemaVersion, String applicationVersion, Environment environment, String input,
                          boolean paced, int warmUpFrames, int frameCount, int measuredFrames, int landmarkFrames,
                          int width, int height, long analyzedMediaMillis, Double processingFramesPerSecond,
                          Double endToEndFramesPerSecond, Double trackingCoverage, long peakUsedHeapBytes,
                          long peakTrackedNativeBytes, Map<Phase, Timing> timings, Map<String, String> models,
                          SessionRecord.Configuration configuration) {}

    private PerformanceBenchmark() {}

    static void command(String[] args) throws IOException, InterruptedException {
        if (args.length < 3) {
            throw new IllegalArgumentException("Usage: benchmark VIDEO OUTPUT_DIRECTORY [WARM_UP_FRAMES] [paced]");
        }
        int warmUp = args.length >= 4 ? Integer.parseInt(args[3]) : 20;
        boolean paced = args.length >= 5 && args[4].equals("paced");
        Path out = Path.of(args[2]);
        Files.createDirectories(out);
        if (args[0].equals("benchmark-fixture")) {
            if (!args[1].equals("synthetic")) {
                throw new IllegalArgumentException("Use benchmark-fixture synthetic OUTPUT_DIRECTORY.");
            }
            for (int width : new int[]{320, 640}) {
                int height = width * 3 / 4;
                Path clip = out.resolve("synthetic-" + width + ".mp4");
                SyntheticVideo.write(clip, width, height);
                write(out.resolve("benchmark-" + width), measure(clip, "Generated geometric face and blank frames",
                        warmUp, paced));
            }
        } else {
            write(out.resolve("benchmark"), measure(Path.of(args[1]), "Locally supplied recorded video", warmUp, paced));
        }
    }

    public static Results measure(Path clip, String input, int warmUp, boolean paced)
            throws IOException, InterruptedException {
        if (warmUp < 0) {
            throw new IllegalArgumentException("Warm-up frame count must be nonnegative.");
        }
        var config = EvaluationRunner.configuration(DetectionProfile.defaults());
        var collector = new Collector(warmUp);
        var record = VideoAnalysis.run(clip, AppData.modelDirectory(), config, paced, collector::accept);
        if (collector.measured.isEmpty()) {
            throw new IOException("The recording needs at least one frame after warm-up.");
        }
        var measured = collector.measured;
        var timings = new EnumMap<Phase, Timing>(Phase.class);
        for (Phase phase : Phase.values()) {
            timings.put(phase, statistics(measured.stream().mapToLong(phase.duration).filter(value -> value > 0).toArray()));
        }
        var runtime = Runtime.getRuntime();
        var system = new Environment(System.getProperty("driveralert.benchmarkHardware", "Unspecified hardware"),
                System.getProperty("os.name") + " " + System.getProperty("os.version"), System.getProperty("os.arch"),
                System.getProperty("java.runtime.version"), runtime.availableProcessors(), runtime.maxMemory());
        double processingTotal = measured.stream().mapToDouble(FramePerformance::processingNanos).sum();
        long measuredWall = collector.lastWall - collector.firstWall;
        double coverage = record.summary().trackingCoverage();
        return new Results(1, AppVersion.current(), system, input, paced, warmUp, collector.count, measured.size(),
                (int) measured.stream().filter(FramePerformance::landmarksAvailable).count(),
                measured.getFirst().width(), measured.getFirst().height(), record.durationMillis(),
                processingTotal > 0 ? measured.size() * 1_000_000_000.0 / processingTotal : null,
                measuredWall > 0 ? (measured.size() - 1) * 1_000_000_000.0 / measuredWall : null,
                Double.isFinite(coverage) ? coverage : null, collector.peakHeap, collector.peakNative, timings,
                Map.of("face", "haarcascade_frontalface_alt2.xml", "landmarks", "lbfmodel.yaml",
                        "OpenCV", "4.11.0", "JavaCV", "1.5.12"), config);
    }

    private static final class Collector {
        private static final int MAX_MEASURED_FRAMES = 500_000;
        private final int warmup;
        private final List<FramePerformance> measured = new ArrayList<>();
        private long firstWall;
        private long lastWall;
        private long peakHeap;
        private long peakNative;
        private int count;

        Collector(int warmup) {
            this.warmup = warmup;
        }

        void accept(FramePerformance frame) {
            if (++count <= warmup) {
                return;
            }
            if (measured.size() == MAX_MEASURED_FRAMES) {
                throw new IllegalArgumentException("Benchmark exceeds the recorded frame limit.");
            }
            if (!measured.isEmpty() && (frame.width() != measured.getFirst().width()
                    || frame.height() != measured.getFirst().height())) {
                throw new IllegalArgumentException("Benchmark requires a constant frame resolution.");
            }
            long now = System.nanoTime();
            if (measured.isEmpty()) {
                firstWall = now;
            }
            lastWall = now;
            measured.add(frame);
            Runtime runtime = Runtime.getRuntime();
            peakHeap = Math.max(peakHeap, runtime.totalMemory() - runtime.freeMemory());
            peakNative = Math.max(peakNative, Pointer.totalBytes());
        }
    }

    static Timing statistics(long[] nanos) {
        if (nanos.length == 0) {
            return new Timing(0, null, null, null);
        }
        java.util.Arrays.sort(nanos);
        int length = nanos.length;
        double median = (nanos[(length - 1) / 2] / 2.0 + nanos[length / 2] / 2.0) / 1_000_000.0;
        double p95 = nanos[(int) Math.ceil(length * .95) - 1] / 1_000_000.0;
        return new Timing(length, java.util.Arrays.stream(nanos).average().orElseThrow() / 1_000_000.0, median, p95);
    }

    private static void write(Path base, Results results) throws IOException {
        AtomicFiles.write(Path.of(base + ".json"), true, stream -> SessionSerializer.write(stream, results));
        AtomicFiles.write(Path.of(base + ".md"), true, stream -> stream.write(markdown(results).getBytes(StandardCharsets.UTF_8)));
    }

    static String markdown(Results report) {
        var result = new StringBuilder("# DriverAlert pipeline benchmark\n\n");
        result.append(String.format(Locale.ROOT, """
                %s · %s · %s · Java %s

                %s, %d × %d, %d source frames over %.2f seconds. Excluded %d warm-up frames.
                Measured %d frames, with %d successful landmark fits. Mode %s.
                Processing throughput %s frames/s. End-to-end delivery %s frames/s.
                Peak sampled heap %.1f MiB. Peak Bytedeco tracked allocations %.1f MiB.

                | Phase | Frames | Mean (ms) | Median (ms) | P95 (ms) |
                | --- | ---: | ---: | ---: | ---: |
                """, report.environment().hardwareLabel(), report.environment().operatingSystem(),
                report.environment().architecture(), report.environment().javaVersion(), report.input(),
                report.width(), report.height(), report.frameCount(), report.analyzedMediaMillis() / 1000.0,
                report.warmUpFrames(), report.measuredFrames(), report.landmarkFrames(),
                report.paced() ? "paced" : "unpaced", format(report.processingFramesPerSecond()),
                format(report.endToEndFramesPerSecond()), report.peakUsedHeapBytes() / 1048576.0,
                report.peakTrackedNativeBytes() / 1048576.0));
        for (var phase : Phase.values()) {
            var timing = report.timings().get(phase);
            result.append(String.format(Locale.ROOT, "| %s | %d | %s | %s | %s |%n", phase,
                    timing.measuredFrames(), format(timing.meanMillis()), format(timing.medianMillis()), format(timing.p95Millis())));
        }
        return result.toString();
    }

    private static String format(Double value) {
        return value == null ? "Unavailable" : String.format(Locale.ROOT, "%.3f", value);
    }
}
