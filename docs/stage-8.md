# Stage 8 · Session history and analytics

Use **Session history → Save latest session** after stopping monitoring or reaching the end of a video. Automatic saving starts off. The checkbox in Session history enables or disables automatic saving of future completed sessions and remembers that choice on this device. A completed record is also held in memory so you can retry a failed write. Returning to Live monitoring keeps the same capture worker.

Search by local date, source or ID. Sort each column by clicking its heading. Select one session to view its summary, filter the timeline, inspect charts or read the initial, final and at-change configuration. Click a chart or move the sample slider with the keyboard to read values and nearby events. Select multiple rows with the platform's selection modifier and choose **Compare selected**. Counts per minute use the elapsed session span or analyzed media span. Sessions can differ in source, coverage and scoring inputs. Comparison displays a notice when scores were produced under different inputs or the configuration history is incomplete.

Exports include summary CSV, timeline CSV, sample CSV, comparison CSV, complete JSON and a printable local HTML report. The file chooser controls the destination. CSV uses UTF-8, CRLF, escaped cells, explicit units and ISO-8601 UTC timestamps. Empty numeric cells and JSON nulls mean unavailable. Numeric negative values remain numeric and text with a potential spreadsheet formula prefix is escaped.

## Storage and privacy

Each schema-version-1 JSON record contains a random UUID, start instant, app version, completion reason, analytical aggregates, applied settings, calibration baselines, timeline and chart samples. macOS stores files under `~/Library/Application Support/DriverAlert/sessions`. Linux uses the absolute XDG data directory or `~/.local/share/driveralert`. Windows uses Local AppData. The `driveralert.dataDir` JVM property overrides the data directory. Records contain source type and aggregated measurements. The schema has no fields for capture images, raw landmarks, audio, source filenames or video paths.

Writes are staged beside the destination before publishing a complete file. An identical session save is idempotent. Colliding IDs with different content are rejected. The history loader skips corrupt or unsupported documents and reports the count. There is no prior persisted schema to migrate. Delete and clear require confirmation and affect session documents in the history directory. Clear includes unreadable UUID-named session files. History work runs on a serial I/O worker.

## Timing and retention

The monitoring worker records events on the observation that confirms or completes them. Video uses normalized presentation time. Webcam uses monotonic time since session start. A confirmation can precede the end of its episode. When a reliable closing boundary is unavailable, interrupted events retain the observed minimum duration. A gap or invalid reading breaks relevant chart segments. Samples start at no more than four routine samples per second, with extra samples around events and availability boundaries. Long histories compact routine samples and increase the interval. A session retains at most 8,192 events and 12,000 chart samples. Omitted event and priority-sample counts are shown in history and exported separately from whole-session statistics. Bars show reliable time in each assessment band and time-weighted contributions from full-score intervals.

Fatigue scores represent experimental observed indicators. Use the app for educational demonstrations while stationary.
