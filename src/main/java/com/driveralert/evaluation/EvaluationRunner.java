package com.driveralert.evaluation;

import com.driveralert.analytics.SessionEvent;
import com.driveralert.analytics.SessionRecord;
import com.driveralert.model.AssessmentSettings;
import com.driveralert.model.DetectionProfile;
import com.driveralert.model.FatigueSettings;
import com.driveralert.model.HeadPoseSettings;
import com.driveralert.service.ObservationReplay;
import com.driveralert.storage.AppData;
import com.driveralert.storage.AtomicFiles;
import com.driveralert.storage.SessionSerializer;
import com.driveralert.util.AppVersion;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;

public final class EvaluationRunner {
    public record IndicatorResult(EvaluationMetrics metrics, List<Miss> missed, List<Detection> falsePositives,
                                  List<Detection> predictions) {}
    public record Miss(String referenceId, long timeMillis) {}
    public record Detection(long timeMillis, Long durationMillis, String state, String detail, Map<String, Double> evidence) {}
    public record Run(String name, SessionRecord.Configuration configuration, long durationMillis, Double trackingCoverage,
                      Double fullScoreCoverage, int directWarnings, int combinedNotifications,
                      Map<SessionEvent.Type, IndicatorResult> indicators, List<Detection> directWarningTimeline,
                      List<Detection> combinedNotificationsTimeline, List<Detection> assessmentTransitions,
                      Double timeWithUnavailableEvidenceSeconds, long omittedEvents) {}
    public record Report(int schemaVersion, String applicationVersion, String dataset, EvaluationDataset.Kind input,
                         EvaluationDataset.Partition partition, String condition, Double baselineEar,
                         Map<SessionEvent.Type, Long> tolerancesMillis, List<Run> runs) {}

    private EvaluationRunner() {}

    public static void main(String[] args) throws Exception {
        if (args.length < 1) {
            throw new IllegalArgumentException("Choose evaluate, benchmark or benchmark-fixture. See docs/evaluation.md.");
        }
        switch (args[0]) {
            case "evaluate" -> {
                if (args.length < 3) {
                    throw new IllegalArgumentException("Usage: evaluate MANIFEST OUTPUT_DIRECTORY");
                }
                evaluate(Path.of(args[1]), Path.of(args[2]));
            }
            case "suite" -> suite(args);
            case "portrait-fixture" -> {
                if (args.length != 3) throw new IllegalArgumentException("Usage: portrait-fixture ASTRONAUT_PNG OUTPUT_MP4");
                SyntheticVideo.portraitMotion(Path.of(args[1]), Path.of(args[2]));
            }
            case "mouth-fixture" -> MouthTraceEvaluation.command();
            case "tracking-annotations" -> TrackingEvaluation.command(args);
            case "vision-benchmark" -> VisionBenchmark.command(args);
            case "distraction-annotations" -> DistractionEvaluation.command(args);
            case "benchmark", "benchmark-fixture" -> PerformanceBenchmark.command(args);
            default -> throw new IllegalArgumentException("Unknown evaluation command.");
        }
    }

    public static Report evaluate(Path manifest, Path output) throws IOException, InterruptedException {
        var dataset = EvaluationDataset.load(manifest);
        var initial = configuration(DetectionProfile.defaults());
        Function<DetectionProfile, SessionRecord.Configuration> configuration = profile ->
                new SessionRecord.Configuration(profile, initial.fatigue(), initial.pose(), initial.assessment(), null);
        SessionRecord fixed = run(dataset, manifest, initial);
        List<Run> runs;
        if (dataset.baselineEar() != null) {
            var personal = configuration.apply(initial.eyes().calibrated(dataset.baselineEar()));
            runs = List.of(summarize("Fixed EAR", dataset, fixed),
                    summarize("Personalized EAR", dataset, run(dataset, manifest, personal)));
        } else {
            runs = List.of(summarize("Fixed EAR", dataset, fixed));
        }
        var report = new Report(1, AppVersion.current(), dataset.name(), dataset.kind(), dataset.partition(), dataset.condition(),
                dataset.baselineEar(), dataset.tolerancesMillis(), runs);
        Files.createDirectories(output);
        AtomicFiles.write(output.resolve("evaluation.json"), true, stream -> SessionSerializer.write(stream, report));
        AtomicFiles.write(output.resolve("evaluation.md"), true, stream ->
                stream.write(markdown(report).getBytes(StandardCharsets.UTF_8)));
        return report;
    }

    private static void suite(String[] args) throws IOException, InterruptedException {
        if (args.length < 4) {
            throw new IllegalArgumentException("Usage: suite OUTPUT_DIRECTORY MANIFEST MANIFEST [MANIFEST ...]");
        }
        Path output = Path.of(args[1]);
        var reports = new java.util.ArrayList<Report>();
        for (int index = 2; index < args.length; index++) {
            reports.add(evaluate(Path.of(args[index]), output.resolve("condition-" + (index - 1))));
        }
        var table = new StringBuilder("# DriverAlert condition comparison\n\n"
                + "| Condition | Input | Partition | Thresholds | Coverage | Direct EAR warnings | Combined notifications |\n"
                + "| --- | --- | --- | --- | ---: | ---: | ---: |\n");
        for (var report : reports) {
            for (var run : report.runs()) {
                table.append(String.format(Locale.ROOT, "| %s | %s | %s | %s | %s | %d | %d |%n",
                        cell(report.condition()), report.input(), report.partition(), run.name(),
                        percent(run.trackingCoverage()), run.directWarnings(), run.combinedNotifications()));
            }
        }
        AtomicFiles.write(output.resolve("conditions.json"), true, stream ->
                SessionSerializer.write(stream, Map.of("schemaVersion", 1, "conditions", reports)));
        AtomicFiles.write(output.resolve("conditions.md"), true, stream ->
                stream.write(table.toString().getBytes(StandardCharsets.UTF_8)));
    }

    private static String cell(String text) {
        return text.replace("|", "&#124;").replace("\n", " ").replace("\r", " ");
    }

    static SessionRecord.Configuration configuration(DetectionProfile eyes) {
        return new SessionRecord.Configuration(eyes, FatigueSettings.defaults(), HeadPoseSettings.defaults(),
                AssessmentSettings.defaults(), null);
    }

    private static SessionRecord run(EvaluationDataset dataset, Path manifest, SessionRecord.Configuration config)
            throws IOException, InterruptedException {
        if (dataset.kind() == EvaluationDataset.Kind.SYNTHETIC_OBSERVATIONS) {
            return ObservationReplay.run(SyntheticObservations.build(), config);
        }
        return VideoAnalysis.run(dataset.resolveRecording(manifest), AppData.modelDirectory(), config, false, null);
    }

    private static Run summarize(String name, EvaluationDataset dataset, SessionRecord record) throws IOException {
        if (record.omittedEvents() > 0) {
            throw new IOException("The event timeline exceeded retention. Use a shorter evaluation recording.");
        }
        var results = new EnumMap<SessionEvent.Type, IndicatorResult>(SessionEvent.Type.class);
        dataset.tolerancesMillis().forEach((type, tolerance) -> {
            var matching = EventMatcher.match(type, dataset.expected(), record.events(), tolerance);
            results.put(type, new IndicatorResult(EvaluationMetrics.calculate(matching),
                    matching.missed().stream().map(event -> new Miss(event.id(), event.timeMillis())).toList(),
                    matching.falsePositives().stream().map(EvaluationRunner::detection).toList(),
                    timeline(record, type)));
        });
        var summary = record.summary();
        var assessment = summary.assessment();
        return new Run(name, record.finalConfiguration(), record.durationMillis(), finite(summary.trackingCoverage()),
                finite(assessment.fullCoverage()), summary.warnings(), assessment.combinedNotifications(), results,
                timeline(record, SessionEvent.Type.EAR_WARNING), timeline(record, SessionEvent.Type.COMBINED_NOTIFICATION),
                timeline(record, SessionEvent.Type.ASSESSMENT_LEVEL), assessment.levelMillis().isEmpty()
                        ? null : assessment.insufficientMillis() / 1000.0, record.omittedEvents());
    }

    private static List<Detection> timeline(SessionRecord record, SessionEvent.Type type) {
        return record.events().stream().filter(event -> event.type() == type).map(EvaluationRunner::detection).toList();
    }

    private static Detection detection(SessionEvent event) {
        return new Detection(event.timeMillis(), event.durationMillis(), event.state().name(), event.detail(), event.measurements());
    }

    private static Double finite(double value) { return Double.isFinite(value) ? value : null; }

    static String markdown(Report report) {
        var result = new StringBuilder("# DriverAlert evaluation\n\n");
        result.append("Input classification ").append(report.input()).append(" · ").append(report.partition()).append("\n\n")
                .append("The table compares detector events against timestamped observations. Physiological and automotive validation are outside scope.\n\n");
        for (var run : report.runs()) {
            result.append("## ").append(run.name()).append("\n\n")
                    .append("Tracking coverage ").append(percent(run.trackingCoverage())).append(". Full-score coverage ")
                    .append(percent(run.fullScoreCoverage())).append(". Direct EAR warnings ").append(run.directWarnings())
                    .append(". Combined notifications ").append(run.combinedNotifications()).append(".\n\n")
                    .append("| Event | Tolerance (ms) | TP | FP | FN | Precision | Recall | F1 | Mean onset latency (ms) |\n")
                    .append("| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: |\n");
            for (var type : SessionEvent.Type.values()) {
                var indicator = run.indicators().get(type);
                if (indicator != null) {
                    var numbers = indicator.metrics();
                    result.append(String.format(Locale.ROOT, "| %s | %d | %d | %d | %d | %s | %s | %s | %s |%n",
                            type.name(), report.tolerancesMillis().get(type), numbers.truePositives(), numbers.falsePositives(),
                            numbers.falseNegatives(), percent(numbers.precision()), percent(numbers.recall()), percent(numbers.f1()),
                            number(numbers.meanOnsetLatencyMillis())));
                }
            }
            result.append("\nDirect EAR warning times (ms) ").append(times(run.directWarningTimeline())).append(".\n\n")
                    .append("Combined notification times (ms) ").append(times(run.combinedNotificationsTimeline())).append(".\n\n");
            for (var type : SessionEvent.Type.values()) {
                var indicator = run.indicators().get(type);
                if (indicator != null && (!indicator.missed().isEmpty() || !indicator.falsePositives().isEmpty())) {
                    result.append("- ").append(type).append(" misses (ms) ")
                            .append(indicator.missed().stream().map(Miss::timeMillis).toList())
                            .append(" and unmatched predictions (ms) ").append(times(indicator.falsePositives())).append(".\n");
                }
            }
            result.append('\n');
        }
        return result.toString();
    }

    private static List<Long> times(List<Detection> events) {
        return events.stream().map(Detection::timeMillis).toList();
    }

    private static String percent(Double value) { return value == null ? "Unavailable" : number(value * 100) + "%"; }
    private static String number(Double value) {
        return value == null ? "Unavailable" : String.format(Locale.ROOT, "%.1f", value);
    }
}
