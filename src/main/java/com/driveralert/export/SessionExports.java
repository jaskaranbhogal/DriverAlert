package com.driveralert.export;

import com.driveralert.analytics.SessionComparisonService;
import com.driveralert.analytics.SessionRecord;
import com.driveralert.storage.AtomicFiles;
import com.driveralert.storage.SessionSerializer;
import com.fasterxml.jackson.databind.JsonNode;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class SessionExports {
    public enum Format {
        SUMMARY("Session summary (CSV)", "csv"), EVENTS("Event timeline (CSV)", "csv"),
        SERIES("Analytical samples (CSV)", "csv"), JSON("Complete session (JSON)", "json"),
        HTML("Printable session report (HTML)", "html"), COMPARISON("Session comparison (CSV)", "csv");

        private final String label;
        private final String extension;
        Format(String label, String extension) { this.label = label; this.extension = extension; }
        public String extension() { return extension; }
        @Override public String toString() { return label; }
    }

    private SessionExports() {}

    public static void write(Path destination, Format format, List<SessionRecord> sessions) throws IOException {
        if (sessions.isEmpty() || format != Format.COMPARISON && sessions.size() != 1) {
            throw new IllegalArgumentException("Select the session or sessions to export.");
        }
        var session = sessions.getFirst();
        AtomicFiles.write(destination, true, output -> {
            if (format == Format.JSON) {
                SessionSerializer.write(output, session);
                return;
            }
            try (var writer = new OutputStreamWriter(output, StandardCharsets.UTF_8)) {
                switch (format) {
                    case SUMMARY -> table(writer, List.of(summary(session)));
                    case EVENTS -> events(writer, session);
                    case SERIES -> samples(writer, session);
                    case HTML -> html(writer, session);
                    case COMPARISON -> comparison(writer, sessions);
                    case JSON -> throw new IllegalStateException("JSON is written separately.");
                }
            }
        });
    }

    private static Map<String, Object> summary(SessionRecord session) {
        var result = new LinkedHashMap<String, Object>();
        result.put("Session ID", session.id().toString());
        result.put("Session start (ISO 8601 UTC)", session.startedAt());
        result.put("Duration (ms)", session.durationMillis());
        result.put("Completion", session.completion().name());
        result.put("Application version", session.applicationVersion());
        result.put("Schema version", session.schemaVersion());
        result.put("Omitted events (count)", session.omittedEvents());
        result.put("Omitted chart boundaries (count)", session.omittedPrioritySamples());
        result.put("Sample interval at end (ms)", session.sampleIntervalMillis());
        flatten("Summary", SessionSerializer.tree(session.summary()), result);
        flatten("Vision and distraction", SessionSerializer.tree(session.distraction()), result);
        flatten("Initial configuration", SessionSerializer.tree(session.initialConfiguration()), result);
        flatten("Final configuration", SessionSerializer.tree(session.finalConfiguration()), result);
        for (var indicator : com.driveralert.model.AssessmentEvidence.Indicator.values()) {
            result.put(indicator.label() + " (average points)", session.averageContributionPoints().get(indicator));
        }
        return result;
    }

    private static void flatten(String path, JsonNode node, Map<String, Object> fields) {
        if (node.isObject()) {
            for (var entry : node.properties()) {
                flatten(path + " / " + header(entry.getKey()), entry.getValue(), fields);
            }
        } else {
            Object value = node.isNull() ? null : node.isNumber() ? node.numberValue()
                    : node.isTextual() ? node.textValue() : node.toString();
            fields.put(path, value);
        }
    }

    private static String header(String key) {
        String label = key.replaceAll("([a-z])([A-Z])", "$1 $2").replace('_', ' ').toLowerCase(Locale.ROOT);
        if (label.endsWith(" millis")) {
            return label.substring(0, label.length() - 7) + " (ms)";
        }
        if (label.endsWith(" percent")) {
            return label.substring(0, label.length() - 8) + " (%)";
        }
        if (label.endsWith(" degrees")) {
            return label.substring(0, label.length() - 8) + " (degrees)";
        }
        if (label.endsWith("coverage")) {
            return label + " (fraction 0–1)";
        }
        return switch (label) {
            case "average fps" -> "average processing FPS (frames/s)";
            case "pitch", "yaw", "roll" -> label + " (degrees)";
            case "average score", "maximum score" -> label + " (points out of 100)";
            default -> label;
        };
    }

    private static void events(Writer writer, SessionRecord record) throws IOException {
        CsvExporter.row(writer, List.of("Session ID", "Event ID", "Category", "Event type", "Source time (ms)",
                "Duration (ms)", "Status", "Explanation", "Detail", "Measurements with units (JSON)",
                "Applied configuration (JSON)"));
        for (var event : record.events()) {
            CsvExporter.row(writer, Arrays.asList(record.id(), event.id(), event.type().category(), event.type(),
                    event.timeMillis(), event.durationMillis(), event.state(), event.type().explanation(), event.detail(),
                    SessionSerializer.json(event.measurements()), event.configuration() == null ? null
                            : SessionSerializer.json(event.configuration())));
        }
    }

    private static void samples(Writer writer, SessionRecord record) throws IOException {
        CsvExporter.row(writer, List.of("Session ID", "Source time (ms)", "Fatigue score (points out of 100)",
                "EAR (ratio)", "MAR (ratio)", "Rolling eye closure (%)", "Pitch (degrees)", "Yaw (degrees)",
                "Roll (degrees)", "Tracking available", "Eye continuity segment", "Mouth continuity segment",
                "Pose continuity segment", "Assessment continuity segment", "Distraction score (points out of 100)",
                "Gaze direction", "Phone status", "Phone confidence (fraction 0–1)", "Distraction continuity segment"));
        for (var point : record.samples()) {
            var distraction = point.distraction();
            CsvExporter.row(writer, Arrays.asList(record.id(), point.timeMillis(), point.fatigueScore(), point.ear(),
                    point.mar(), point.closurePercent(), point.pitchDegrees(), point.yawDegrees(), point.rollDegrees(),
                    point.tracking(), point.eyeSegment(), point.mouthSegment(), point.poseSegment(), point.assessmentSegment(),
                    distraction == null ? null : distraction.score(), distraction == null ? null : distraction.gaze(),
                    distraction == null ? null : distraction.phone(), distraction == null ? null : distraction.phoneConfidence(),
                    distraction == null ? null : distraction.segment()));
        }
    }

    private static void comparison(Writer writer, List<SessionRecord> records) throws IOException {
        var comparison = SessionComparisonService.compare(records);
        var rows = new ArrayList<Map<String, Object>>();
        for (var row : comparison.rows()) {
            var values = new LinkedHashMap<String, Object>();
            values.put("Scoring configurations equivalent", comparison.comparableScores());
            values.put("Distraction configurations equivalent", comparison.comparableDistraction());
            values.put("Interpretation", "Experimental observed indicators. Educational use.");
            values.put("Direct EAR warnings per session minute", row.earWarningsPerMinute());
            values.put("Potential yawns per session minute", row.yawnsPerMinute());
            values.put("Potential nods per session minute", row.nodsPerMinute());
            values.put("Blinks per session minute", row.blinksPerMinute());
            values.put("Combined notifications per session minute", row.combinedPerMinute());
            values.put("Latest available rolling eye closure (%)", row.latestRollingClosurePercent());
            values.putAll(summary(row.session()));
            rows.add(values);
        }
        table(writer, rows);
    }

    private static void table(Writer writer, List<Map<String, Object>> rows) throws IOException {
        var columns = rows.stream().flatMap(row -> row.keySet().stream()).distinct().toList();
        CsvExporter.row(writer, columns);
        for (var row : rows) {
            CsvExporter.row(writer, columns.stream().map(row::get).toList());
        }
    }

    private static void html(Writer writer, SessionRecord session) throws IOException {
        writer.write("""
                <!doctype html><html lang="en"><meta charset="utf-8"><title>DriverAlert session report</title>
                <style>body{font:16px system-ui;max-width:65rem;margin:2rem auto;padding:0 1rem;color:#182736}
                table{border-collapse:collapse;width:100%}td,th{padding:.4rem;border-bottom:1px solid #ccd7e0;text-align:left}
                tr{break-inside:avoid}h1,h2{break-after:avoid}</style>
                <main><h1>DriverAlert session report</h1>
                <p>Experimental observed indicators for educational use. Use DriverAlert while stationary.</p>
                <h2>Session statistics</h2><table><tbody>
                """);
        for (var entry : summary(session).entrySet()) {
            writer.write("<tr><th>" + escape(entry.getKey()) + "</th><td>" + escape(entry.getValue()) + "</td></tr>\n");
        }
        writer.write("</tbody></table><h2>Event timeline</h2><table><thead><tr><th>Source time (ms)</th>"
                + "<th>Event</th><th>Duration (ms)</th><th>Status</th></tr></thead><tbody>");
        for (var event : session.events()) {
            writer.write("<tr><td>" + event.timeMillis() + "</td><td>" + escape(event.type().explanation())
                    + "</td><td>" + escape(event.durationMillis()) + "</td><td>" + event.state() + "</td></tr>\n");
        }
        writer.write("</tbody></table></main></html>");
    }

    private static String escape(Object value) {
        return value == null ? "Unavailable" : value.toString().replace("&", "&amp;").replace("<", "&lt;")
                .replace(">", "&gt;").replace("\"", "&quot;").replace("'", "&#39;");
    }
}
