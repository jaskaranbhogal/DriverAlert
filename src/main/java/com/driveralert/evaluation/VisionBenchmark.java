package com.driveralert.evaluation;

import com.driveralert.capture.InputSource;
import com.driveralert.model.DistractionSettings;
import com.driveralert.model.MonitoringSettings;
import com.driveralert.model.VisionSettings;
import com.driveralert.model.VisionSettings.Provider;
import com.driveralert.service.MonitoringService;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Locale;
import java.util.function.ToLongFunction;
import java.util.concurrent.TimeUnit;

final class VisionBenchmark {
    private VisionBenchmark() {}

    static void command(String[] args) throws Exception {
        if (args.length != 3) throw new IllegalArgumentException("Usage: vision-benchmark CLIP MODEL_DIRECTORY");
        System.out.println("Requested\tActive\tFrames\tFaces fitted\tGaze coverage\tFace p50/p95 ms\tPhone p50/p95 ms");
        for (var provider : new Provider[] {Provider.LEGACY, Provider.MODERN}) {
            var frames = new ArrayList<MonitoringService.FramePerformance>();
            var settings = VisionSettings.defaults();
            var counts = new long[2];
            try (var service = new MonitoringService(Path.of(args[2]), MonitoringSettings.defaults(), false, frame -> {
                counts[0]++;
                if (frame.landmarksAvailable()) counts[1]++;
                if (frames.size() < 100_000) frames.add(frame);
            })) {
                service.configureVision(new VisionSettings(provider, false, false, false, true, false,
                        settings.phoneConfidence(), settings.phoneIntervalMillis()), DistractionSettings.defaults());
                service.selectSource(InputSource.video(Path.of(args[1])));
                if (!service.start()) throw new IOException("Could not start benchmark");
                while (true) {
                    var snapshot = service.latest();
                    if (snapshot.state() == MonitoringService.State.COMPLETED) break;
                    if (snapshot.state() == MonitoringService.State.FAILED || snapshot.isStale(System.nanoTime())) {
                        throw new IOException("Benchmark failed: " + snapshot.error());
                    }
                    TimeUnit.MILLISECONDS.sleep(12);
                }
                var analytics = service.completedRecord().distraction();
                if (analytics == null || !provider.name().equals(analytics.provider())) {
                    throw new IOException("Requested " + provider + " did not initialize");
                }
                System.out.printf(Locale.ROOT, "%s\t%s\t%d\t%d\t%s\t%s\t%s%n", provider, analytics.provider(),
                        counts[0], counts[1],
                        analytics.gazeCoverage() == null ? "unavailable" : String.format(Locale.ROOT, "%.1f%%",
                                analytics.gazeCoverage() * 100),
                        percentiles(frames, frame -> frame.faceNanos() + frame.landmarkNanos()),
                        percentiles(frames, MonitoringService.FramePerformance::objectNanos));
            }
        }
    }

    private static String percentiles(ArrayList<MonitoringService.FramePerformance> frames,
                                      ToLongFunction<MonitoringService.FramePerformance> sample) {
        var values = frames.stream().mapToLong(sample).filter(value -> value > 0).sorted().toArray();
        if (values.length == 0) return "unavailable";
        return String.format(Locale.ROOT, "%.2f / %.2f (n=%d)", percentile(values, .5), percentile(values, .95), values.length);
    }

    private static double percentile(long[] values, double quantile) {
        return values[(int) Math.ceil(values.length * quantile) - 1] / 1_000_000.0;
    }
}
