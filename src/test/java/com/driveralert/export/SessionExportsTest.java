package com.driveralert.export;

import com.driveralert.analytics.SessionRecord;
import com.driveralert.analytics.SessionTimeline;
import com.driveralert.capture.InputSource;
import com.driveralert.storage.SessionSerializer;
import java.io.IOException;
import java.io.StringWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static com.driveralert.analytics.SessionTimelineTest.defaults;
import static com.driveralert.analytics.SessionTimelineTest.summary;
import static org.junit.jupiter.api.Assertions.*;

class SessionExportsTest {
    @TempDir Path temporary;

    @Test
    void quotesCsvAndGuardsTextFormulasWhilePreservingNumbers() throws IOException {
        var writer = new StringWriter();
        CsvExporter.row(writer, Arrays.asList("x,\"y\"", "  =SUM(1)", "\t@value", -8.0, null, Double.NaN));
        assertEquals("\"x,\"\"y\"\"\",\"'  =SUM(1)\",\"'\t@value\",\"-8.0\",,\r\n", writer.toString());
    }

    @Test
    void exportsEachFormatAndReportsDestinationFailures() throws IOException {
        var first = record(true);
        var json = temporary.resolve("complete.json");
        SessionExports.write(json, SessionExports.Format.JSON, List.of(first));
        assertEquals(first, SessionSerializer.read(json));
        assertTrue(Files.readString(json).contains("YOLOX-Nano"));
        for (var format : SessionExports.Format.values()) {
            Path path = temporary.resolve(format.name() + "." + format.extension());
            SessionExports.write(path, format, format == SessionExports.Format.COMPARISON
                    ? List.of(first, record()) : List.of(first));
            assertTrue(Files.size(path) > 50);
        }
        assertTrue(Files.readString(temporary.resolve("SERIES.csv")).contains("Gaze direction"));
        assertTrue(Files.readString(temporary.resolve("HTML.html")).contains("YOLOX-Nano"));
        assertThrows(IOException.class,
                () -> SessionExports.write(temporary.resolve("missing/result.csv"), SessionExports.Format.SUMMARY, List.of(first)));
    }

    private static SessionRecord record() {
        return record(false);
    }

    private static SessionRecord record(boolean advanced) {
        return new SessionTimeline(InputSource.Type.VIDEO, 0, defaults())
                .finish(summary(1000), SessionRecord.Completion.END_OF_VIDEO, advanced
                        ? new com.driveralert.model.DistractionSummary("MODERN", "Face Mesh V2", "YOLOX-Nano",
                        com.driveralert.model.GazeReading.Calibration.defaults(), .7, .9, .7, 10.0, 20.0,
                        0, 0, 0, 2, 1, 0, 0, 12.0, 19.0,
                        com.driveralert.model.DistractionSettings.defaults()) : null);
    }
}
