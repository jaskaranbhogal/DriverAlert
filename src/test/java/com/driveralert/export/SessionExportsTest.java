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
        var first = record();
        var json = temporary.resolve("complete.json");
        SessionExports.write(json, SessionExports.Format.JSON, List.of(first));
        assertEquals(first, SessionSerializer.read(json));
        for (var format : SessionExports.Format.values()) {
            Path path = temporary.resolve(format.name() + "." + format.extension());
            SessionExports.write(path, format, format == SessionExports.Format.COMPARISON
                    ? List.of(first, record()) : List.of(first));
            assertTrue(Files.size(path) > 50);
        }
        assertThrows(IOException.class,
                () -> SessionExports.write(temporary.resolve("missing/result.csv"), SessionExports.Format.SUMMARY, List.of(first)));
    }

    private static SessionRecord record() {
        return new SessionTimeline(InputSource.Type.VIDEO, 0, defaults())
                .finish(summary(1000), SessionRecord.Completion.END_OF_VIDEO);
    }
}
