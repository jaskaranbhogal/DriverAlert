package com.driveralert.ui;

import com.driveralert.analytics.SessionComparisonService;
import com.driveralert.analytics.SessionEvent;
import com.driveralert.analytics.SessionHistoryService;
import com.driveralert.analytics.SessionRecord;
import com.driveralert.export.SessionExports;
import com.driveralert.storage.AppData;
import com.driveralert.storage.JsonSessionRepository;
import com.driveralert.storage.SessionSerializer;
import java.io.IOException;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;
import javafx.application.Platform;
import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.collections.FXCollections;
import javafx.collections.transformation.FilteredList;
import javafx.collections.transformation.SortedList;
import javafx.geometry.Insets;
import javafx.scene.Node;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.SelectionMode;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.control.TableCell;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;

import static com.driveralert.ui.WorkspaceCards.*;

public final class SessionHistoryView extends VBox implements AutoCloseable {
    private static final DateTimeFormatter LOCAL_DATE = DateTimeFormatter.ofPattern("dd MMM · HH:mm:ss", Locale.ROOT);
    private final SessionHistoryService storage;
    private final TableView<SessionRecord> table = new TableView<>();
    private final javafx.collections.ObservableList<SessionRecord> records = FXCollections.observableArrayList();
    private final FilteredList<SessionRecord> filtered = new FilteredList<>(records);
    private final Label status = muted("");
    private final Label retention = muted("");
    private final Label selection = muted("Select a saved session to review its details.");
    private final BorderPane details = new BorderPane();
    private final CheckBox automatic = new CheckBox("Save completed sessions automatically on this device");
    private final Button save = new Button("Save latest session");
    private final Button compare = new Button("Compare selected…");
    private final Button delete = new Button("Delete selected…");
    private final ComboBox<SessionExports.Format> formats = new ComboBox<>();
    private final Button export = new Button("Export…");
    private final Label duration = muted("—");
    private final Label alerts = muted("—");
    private final Label fps = muted("—");
    private final Label averageBlink = muted("—");
    private final Label summaryProfile = muted("");
    private final Label summaryThresholds = muted("");
    private final Label summaryEvents = muted("");
    private Supplier<SessionRecord> latest = () -> null;
    private int unreadable;
    private volatile boolean closed;

    public SessionHistoryView() {
        var data = AppData.directory();
        storage = new SessionHistoryService(new JsonSessionRepository(data.resolve("sessions")), data.resolve("auto-save"));
        setSpacing(12);
        setMinWidth(0);
        var heading = header("Session history", "Review past monitoring sessions and their safety events.");
        var privacy = muted("History stays on this device. Saved sessions contain measurements and events.");
        var search = new TextField();
        search.setPromptText("Search date, source, or session ID");
        search.setAccessibleText("Search saved sessions");
        search.setPrefColumnCount(20);
        search.textProperty().addListener((observable, previous, query) -> applySearch(query));
        var reload = button("Refresh", () -> load(""));
        var clear = button("Clear history…", this::clear);
        var actions = new FlowPane(8, 7, search, reload, save, compare, delete, clear);
        save.setDisable(true);
        save.setOnAction(event -> saveLatest());
        compare.setOnAction(event -> compare());
        delete.setOnAction(event -> delete());
        automatic.setDisable(true);
        automatic.setOnAction(event -> {
            automatic.setDisable(true);
            respond(storage.setAutomatic(automatic.isSelected()), enabled -> {
                automatic.setDisable(false);
                status.setText(enabled ? "Automatic saving is on for future completed sessions." : "Automatic saving is off.");
            }, () -> {
                automatic.setSelected(storage.automatic());
                automatic.setDisable(false);
                status.setText("Could not update automatic saving. Check local data access.");
            });
        });
        setupSessionTable();
        formats.getItems().setAll(Arrays.stream(SessionExports.Format.values())
                .filter(format -> format != SessionExports.Format.COMPARISON).toList());
        formats.setValue(SessionExports.Format.JSON);
        formats.setAccessibleText("Session export format");
        formats.setMinWidth(0);
        formats.setPrefWidth(160);
        formats.setDisable(true);
        export.setDisable(true);
        export.setOnAction(event -> {
            var session = table.getSelectionModel().getSelectedItem();
            if (session != null) {
                chooseExport(formats.getValue(), List.of(session));
            }
        });
        details.setCenter(muted("Complete a monitoring session, then use Save latest session."));
        details.getStyleClass().add("history-details");
        VBox.setVgrow(details, Priority.ALWAYS);
        var sessions = card("Monitoring sessions", actions, table);
        table.setPrefHeight(154);
        var overview = card("Session summary", selection, summaryProfile, summaryThresholds, summaryEvents,
                new FlowPane(7, 6, formats, export));
        var events = card("Event log and session details", retention, details);
        details.setPrefHeight(290);
        details.setMinWidth(0);
        getChildren().addAll(heading, metrics(WorkspaceCards.metric("Duration", duration), WorkspaceCards.metric("Safety alerts", alerts),
                WorkspaceCards.metric("Frame rate", fps), WorkspaceCards.metric("Avg. blink", averageBlink)), columns(65, sessions, overview),
                events, automatic, privacy, status);
        respond(storage.initialize(), enabled -> {
            automatic.setSelected(enabled);
            automatic.setDisable(false);
        }, () -> {
            automatic.setDisable(false);
            status.setText("Could not read the automatic saving preference.");
        });
        load("");
    }

    public void setLatestSession(Supplier<SessionRecord> latest) {
        this.latest = latest;
        save.setDisable(latest.get() == null);
    }

    /** Called by monitoring. Only enqueues storage and UI work. */
    public void completedOnWorker(SessionRecord record) {
        Platform.runLater(() -> {
            if (!closed) {
                save.setDisable(false);
            }
        });
        if (storage.automatic()) {
            respond(storage.saveAutomatically(record), ignored -> load("Completed session saved automatically."),
                    () -> status.setText("Automatic save failed. Use Save latest session to retry."));
        }
    }

    private void setupSessionTable() {
        var sorted = new SortedList<>(filtered);
        sorted.comparatorProperty().bind(table.comparatorProperty());
        table.setItems(sorted);
        table.getSelectionModel().setSelectionMode(SelectionMode.MULTIPLE);
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        table.setPlaceholder(muted("There are no saved sessions matching this view."));
        table.setPrefHeight(166);
        table.setMinHeight(120);
        table.setAccessibleText("Saved sessions. Select multiple rows to compare.");
        TableColumn<SessionRecord, Instant> date = column("Started", row -> Instant.parse(row.startedAt()), instant -> LOCAL_DATE.format(instant.atZone(ZoneId.systemDefault())));
        date.setPrefWidth(175);
        table.getColumns().add(date);
        table.getColumns().add(column("Source", row -> row.summary().source(), type -> type == com.driveralert.capture.InputSource.Type.VIDEO ? "Video" : "Webcam"));
        table.getColumns().add(column("Duration", SessionRecord::durationMillis, SessionHistoryView::seconds));
        table.getColumns().add(column("Alerts", row -> row.summary().warnings(), Object::toString));
        var optional = List.of(
                column("Avg. score", (SessionRecord row) -> number(row.summary().assessment().averageScore().orElse(Double.NaN)),
                        SessionHistoryView::decimal),
                column("Max. score", (SessionRecord row) -> number(row.summary().assessment().maximumScore().orElse(Double.NaN)),
                        SessionHistoryView::decimal),
                column("Combined", (SessionRecord row) -> row.summary().assessment().combinedNotifications(), Object::toString),
                column("Yawns", (SessionRecord row) -> row.summary().fatigue().potentialYawns(), Object::toString),
                column("Nods", (SessionRecord row) -> row.summary().pose().potentialNods(), Object::toString),
                column("Tracking", (SessionRecord row) -> number(row.summary().trackingCoverage()), SessionHistoryView::percentage));
        optional.forEach(column -> column.setVisible(false));
        table.getColumns().addAll(optional);
        table.setTableMenuButtonVisible(true);
        date.setSortType(TableColumn.SortType.DESCENDING);
        table.getSortOrder().add(date);
        table.getSelectionModel().getSelectedItems().addListener((javafx.collections.ListChangeListener<SessionRecord>) change ->
                updateSelection());
        updateSelection();
    }

    private void applySearch(String query) {
        String needle = query.strip().toLowerCase(Locale.ROOT);
        filtered.setPredicate(row -> (row.startedAt() + " " + date(row) + " " + row.summary().source() + " "
                + row.completion() + " " + row.id()).toLowerCase(Locale.ROOT).contains(needle));
    }

    private void updateSelection() {
        var selected = table.getSelectionModel().getSelectedItems();
        int count = selected.size();
        var session = count == 0 ? null : selected.getLast();
        compare.setDisable(count < 2);
        delete.setDisable(count == 0);
        formats.setDisable(count != 1);
        export.setDisable(count != 1);
        renderOverview(count == 1 ? session : null);
        if (session == null) {
            selection.setText("Select a saved session to review its details.");
            retention.setText("");
            retention.setVisible(false);
            retention.setManaged(false);
            details.setCenter(muted("Session details will appear here."));
            return;
        }
        selection.setText(count == 1 ? date(session) + "  ·  " + label(session.completion()) : count + " sessions selected");
        String warning = session.samples().isEmpty() ? "Historical samples unavailable. " : "";
        if (session.omittedEvents() > 0 || session.omittedPrioritySamples() > 0) {
            warning += String.format(Locale.ROOT, "Retention limit reached. %d events and %d chart boundaries omitted.",
                    session.omittedEvents(), session.omittedPrioritySamples());
        }
        retention.setText(warning.strip());
        retention.setManaged(!warning.isBlank());
        retention.setVisible(!warning.isBlank());
        if (count != 1) {
            details.setCenter(muted("Use Compare selected to review metrics and applied settings side by side."));
            return;
        }
        var tabs = new TabPane(tab("Summary", SessionSummaryDialog.content(session.summary(), session.distraction())),
                tab("Timeline", eventTable(session)), tab("Charts", new HistoricalChart(session)),
                tab("Configuration", config(session)));
        tabs.getSelectionModel().select(1);
        details.setCenter(tabs);
    }

    private void renderOverview(SessionRecord session) {
        boolean available = session != null;
        duration.setText(available ? DashboardReadings.duration(session.durationMillis() / 1000) : "—");
        alerts.setText(available ? Integer.toString(session.summary().warnings()) : "—");
        fps.setText(available ? DashboardReadings.fps(true, session.summary().averageFps()) : "—");
        averageBlink.setText(available && session.summary().fatigue().eyeEvents().averageBlinkMillis().isPresent()
                ? session.summary().fatigue().eyeEvents().averageBlinkMillis().getAsLong() + " ms" : "—");
        for (var field : List.of(summaryProfile, summaryThresholds, summaryEvents)) {
            field.setVisible(available);
            field.setManaged(available);
        }
        if (available) {
            var profile = session.finalConfiguration().eyes();
            var settings = profile.effective();
            summaryProfile.setText(label(session.summary().source()) + " · " + label(profile.mode()) + " calibration profile");
            summaryThresholds.setText(String.format(Locale.ROOT, "Close %.3f  /  Reopen %.3f",
                    settings.closureThreshold(), settings.reopeningThreshold()));
            summaryEvents.setText(session.summary().cautions() + " warnings · " + session.summary().warnings() + " critical alerts");
        }
    }

    private Node eventTable(SessionRecord session) {
        var events = new FilteredList<>(FXCollections.observableArrayList(session.events()));
        var table = new TableView<SessionEvent>();
        var sorted = new SortedList<>(events);
        sorted.comparatorProperty().bind(table.comparatorProperty());
        table.setItems(sorted);
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        table.setAccessibleText("Session event timeline");
        table.setPlaceholder(muted("No recorded events in this category."));
        table.getColumns().add(column("Source time", SessionEvent::timeMillis, SessionHistoryView::seconds));
        TableColumn<SessionEvent, String> name = column("Event", event -> event.type().explanation(), Function.identity());
        name.setPrefWidth(292);
        table.getColumns().add(name);
        table.getColumns().add(column("Duration", SessionEvent::durationMillis, SessionHistoryView::seconds));
        table.getColumns().add(column("Status", SessionEvent::state, SessionHistoryView::label));
        var category = new ComboBox<String>();
        category.getItems().add("All event categories");
        for (var value : SessionEvent.Category.values()) {
            category.getItems().add(label(value));
        }
        category.getSelectionModel().selectFirst();
        category.setAccessibleText("Filter events by category");
        category.getSelectionModel().selectedIndexProperty().addListener((observable, before, index) ->
                events.setPredicate(event -> index.intValue() <= 0 || event.type().category().ordinal() == index.intValue() - 1));
        var description = muted("Select an event to inspect its measurements.");
        table.getSelectionModel().selectedItemProperty().addListener((observable, before, event) -> {
            if (event != null) {
                description.setText(event.type().explanation() + (event.detail().isEmpty() ? "" : " · " + event.detail())
                        + (event.measurements().isEmpty() ? "" : "\n" + event.measurements())
                        + (event.configuration() == null ? "" : "\nApplied settings  " + summaryConfig(event.configuration())));
            }
        });
        var content = new VBox(7, category, table, description);
        content.setPadding(new Insets(8));
        VBox.setVgrow(table, Priority.ALWAYS);
        return content;
    }

    private Node config(SessionRecord record) {
        var text = new TextArea();
        text.setAccessibleText("Initial and final configurations");
        text.setEditable(false);
        text.setWrapText(true);
        var message = new StringBuilder("Initial configuration\n").append(summaryConfig(record.initialConfiguration()))
                .append("\n\nFinal configuration\n").append(summaryConfig(record.finalConfiguration()));
        for (var event : record.events()) {
            if (event.configuration() != null) {
                message.append("\n\n").append(seconds(event.timeMillis())).append("\n").append(summaryConfig(event.configuration()));
            }
        }
        text.setText(message.toString());
        return text;
    }

    private void load(String message) {
        UUID selected = table.getSelectionModel().getSelectedItem() == null ? null
                : table.getSelectionModel().getSelectedItem().id();
        status.setText("Loading session history…");
        respond(storage.load(), history -> {
            records.setAll(history.sessions());
            if (selected != null) {
                table.getItems().stream().filter(record -> record.id().equals(selected)).findFirst()
                        .ifPresent(table.getSelectionModel()::select);
            }
            unreadable = history.unreadableFiles();
            String skipped = unreadable == 0 ? "" : unreadable + " unreadable or unsupported session file(s) skipped.";
            status.setText((message + " " + skipped).strip());
            updateSelection();
        }, () -> status.setText("Could not load session history. Check local data access and refresh."));
    }

    private void saveLatest() {
        SessionRecord latest = this.latest.get();
        if (latest == null) {
            return;
        }
        save.setDisable(true);
        status.setText("Saving session…");
        respond(storage.save(latest), ignored -> {
            save.setDisable(false);
            load("Latest session saved.");
        }, () -> {
            save.setDisable(false);
            status.setText("Could not save this session. Check local data access.");
        });
    }

    private void delete() {
        var selected = List.copyOf(table.getSelectionModel().getSelectedItems());
        if (!selected.isEmpty() && confirm("Delete selected sessions?", selected.size() + " saved session(s) will be removed.")) {
            var deletions = selected.stream().map(session -> storage.delete(session.id())).toArray(CompletableFuture[]::new);
            respond(CompletableFuture.allOf(deletions), ignored -> load("Selected sessions deleted."),
                    () -> load("A history change failed. Review the remaining sessions."));
        }
    }

    private void clear() {
        if (table.getItems().isEmpty() && filtered.getSource().isEmpty() && unreadable == 0) {
            status.setText("There is no saved history to clear.");
            return;
        }
        if (confirm("Clear all session history?", "All saved session files on this device will be removed, including unreadable records.")) {
            respond(storage.clear(), count -> load(count + " saved session file(s) removed."),
                    () -> load("History could not be fully cleared. Review the remaining sessions."));
        }
    }

    private void compare() {
        var sessions = List.copyOf(table.getSelectionModel().getSelectedItems());
        if (sessions.size() < 2) {
            return;
        }
        var comparison = SessionComparisonService.compare(sessions);
        var dialog = new Dialog<Void>();
        dialog.initOwner(getScene().getWindow());
        dialog.setTitle("DriverAlert · Session comparison");
        dialog.setResizable(true);
        var pane = dialog.getDialogPane();
        pane.getStylesheets().add(getClass().getResource("/css/styles.css").toExternalForm());
        pane.getStyleClass().add("session-summary");
        pane.getButtonTypes().add(ButtonType.CLOSE);
        var notice = muted(comparison.comparableScores()
                ? "Scoring inputs match. Rates use total session time."
                : "Fatigue scoring inputs differ or changed. Review each configuration before interpreting score differences.");
        notice.setText(notice.getText() + (comparison.comparableDistraction()
                ? " Distraction providers, models and score settings match."
                : " Distraction measures may be unavailable or use different configurations."));
        var metricTable = new TableView<CompareMetric>();
        metricTable.setAccessibleText("Session metric comparison");
        var metricColumn = column("Metric", CompareMetric::name, Function.identity());
        metricColumn.setPrefWidth(230);
        metricTable.getColumns().add(metricColumn);
        for (int index = 0; index < sessions.size(); index++) {
            int position = index;
            var column = column(date(sessions.get(index)), (CompareMetric metric) -> metric.values().get(position), Function.identity());
            column.setPrefWidth(178);
            metricTable.getColumns().add(column);
        }
        var rows = comparison.rows();
        metricTable.getItems().setAll(List.of(
                metric("Source", rows, r -> label(r.session().summary().source())),
                metric("Duration", rows, r -> seconds(r.session().durationMillis())),
                metric("Average fatigue score", rows, r -> decimal(number(r.session().summary().assessment().averageScore().orElse(Double.NaN)))),
                metric("Maximum fatigue score", rows, r -> decimal(number(r.session().summary().assessment().maximumScore().orElse(Double.NaN)))),
                metric("Mean distraction score", rows, r -> decimal(r.session().distraction() == null
                        ? null : r.session().distraction().averageScore())),
                metric("Gaze coverage", rows, r -> percentage(r.session().distraction() == null
                        ? null : r.session().distraction().gazeCoverage())),
                metric("Object coverage", rows, r -> percentage(r.session().distraction() == null
                        ? null : r.session().distraction().objectCoverage())),
                metric("Distraction warnings", rows, r -> r.session().distraction() == null ? "Unavailable"
                        : Integer.toString(r.session().distraction().warnings())),
                metric("Direct EAR warnings", rows, r -> countRate(r.session().summary().warnings(), r.earWarningsPerMinute())),
                metric("Combined notifications", rows, r -> countRate(r.session().summary().assessment().combinedNotifications(), r.combinedPerMinute())),
                metric("Potential yawns", rows, r -> countRate(r.session().summary().fatigue().potentialYawns(), r.yawnsPerMinute())),
                metric("Potential nods", rows, r -> countRate(r.session().summary().pose().potentialNods(), r.nodsPerMinute())),
                metric("Blinks", rows, r -> countRate(r.session().summary().blinks(), r.blinksPerMinute())),
                metric("Average blink duration", rows, r -> r.session().summary().fatigue().eyeEvents().averageBlinkMillis().stream()
                        .mapToObj(SessionHistoryView::seconds).findFirst().orElse("Unavailable")),
                metric("Longest blink duration", rows, r -> r.session().summary().fatigue().eyeEvents().longestBlinkMillis().stream()
                        .mapToObj(SessionHistoryView::seconds).findFirst().orElse("Unavailable")),
                metric("Extended closures", rows, r -> Integer.toString(r.session().summary().fatigue().eyeEvents().extendedClosures())),
                metric("Latest rolling eye closure", rows, r -> percentValue(r.latestRollingClosurePercent())),
                metric("Session-wide eye closure", rows, r -> percentValue(number(r.session().summary().fatigue().sessionEyeClosurePercent()))),
                metric("Processing FPS", rows, r -> decimal(number(r.session().summary().averageFps()))),
                metric("Tracking coverage", rows, r -> percentage(number(r.session().summary().trackingCoverage())))));
        var configurations = new ComboBox<String>();
        configurations.setAccessibleText("Session configuration to inspect");
        for (var session : sessions) {
            configurations.getItems().add(date(session) + " · " + session.id().toString().substring(0, 8));
        }
        var configuration = new BorderPane();
        configuration.setMinHeight(95);
        configurations.getSelectionModel().selectedIndexProperty().addListener((observable, previous, index) ->
                configuration.setCenter(config(sessions.get(index.intValue()))));
        configurations.getSelectionModel().selectFirst();
        var comparisonStatus = muted("");
        var actions = new FlowPane(8, 6, configurations, button("Export comparison…",
                () -> chooseExport(SessionExports.Format.COMPARISON, sessions, pane.getScene().getWindow(), comparisonStatus)));
        var content = new VBox(10, notice, metricTable, actions, configuration, comparisonStatus);
        content.setPadding(new Insets(12));
        content.setPrefSize(720, 490);
        VBox.setVgrow(metricTable, Priority.ALWAYS);
        pane.setContent(content);
        dialog.show();
    }

    private void chooseExport(SessionExports.Format format, List<SessionRecord> sessions) {
        chooseExport(format, sessions, getScene().getWindow(), status);
    }

    private void chooseExport(SessionExports.Format format, List<SessionRecord> sessions,
                              javafx.stage.Window owner, Label feedback) {
        var chooser = new FileChooser();
        chooser.setTitle("Export DriverAlert data");
        chooser.setInitialFileName("driveralert-" + format.name().toLowerCase(Locale.ROOT) + "." + format.extension());
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter(format.toString(), "*." + format.extension()));
        var file = chooser.showSaveDialog(owner);
        if (file == null) {
            return;
        }
        feedback.setText("Exporting " + format + "…");
        respond(storage.submit(() -> {
            SessionExports.write(file.toPath(), format, sessions);
            return null;
        }), ignored -> feedback.setText("Export complete · " + format), () ->
                feedback.setText("Could not export. Choose a writable destination and try again."));
    }

    private boolean confirm(String title, String explanation) {
        var dialog = new Alert(Alert.AlertType.CONFIRMATION, explanation, ButtonType.CANCEL, ButtonType.OK);
        dialog.initOwner(getScene().getWindow());
        dialog.setTitle("DriverAlert · Session history");
        dialog.setHeaderText(title);
        return dialog.showAndWait().orElse(ButtonType.CANCEL) == ButtonType.OK;
    }

    private <T> void respond(CompletableFuture<T> future, Consumer<T> done, Runnable failed) {
        future.whenComplete((value, error) -> Platform.runLater(() -> {
            if (!closed) {
                if (error == null) {
                    done.accept(value);
                } else {
                    failed.run();
                }
            }
        }));
    }

    private static <R, T> TableColumn<R, T> column(String name, Function<R, T> get, Function<T, String> format) {
        var column = new TableColumn<R, T>(name);
        column.setCellValueFactory(cell -> new ReadOnlyObjectWrapper<>(get.apply(cell.getValue())));
        column.setCellFactory(ignored -> new TableCell<R, T>() {
            @Override
            protected void updateItem(T value, boolean empty) {
                super.updateItem(value, empty);
                setText(empty ? null : value == null ? "—" : format.apply(value));
            }
        });
        return column;
    }

    private static Tab tab(String label, Node content) {
        var tab = new Tab(label, content);
        tab.setClosable(false);
        return tab;
    }

    private static Label muted(String text) {
        var label = new Label(text);
        label.getStyleClass().add("muted");
        label.setWrapText(true);
        return label;
    }

    private static Button button(String title, Runnable action) {
        var button = new Button(title);
        button.setOnAction(event -> action.run());
        return button;
    }

    private static String date(SessionRecord session) {
        return LOCAL_DATE.format(Instant.parse(session.startedAt()).atZone(ZoneId.systemDefault()));
    }

    private static String summaryConfig(SessionRecord.Configuration configuration) {
        try {
            return SessionSerializer.json(configuration);
        } catch (IOException e) {
            return "Configuration unavailable.";
        }
    }

    private static String seconds(long millis) { return String.format(Locale.ROOT, "%.2f s", millis / 1000.0); }
    private static Double number(double value) { return Double.isFinite(value) ? value : null; }
    private static String decimal(Double value) { return value == null ? "—" : String.format(Locale.ROOT, "%.1f", value); }
    private static String percentValue(Double percent) { return percent == null ? "—" : decimal(percent) + "%"; }
    private static String percentage(Double fraction) { return fraction == null ? "—" : percentValue(fraction * 100); }
    private static String label(Enum<?> value) {
        String text = value.name().replace('_', ' ').toLowerCase(Locale.ROOT);
        return Character.toUpperCase(text.charAt(0)) + text.substring(1);
    }

    private record CompareMetric(String name, List<String> values) {}

    private static CompareMetric metric(String name, List<SessionComparisonService.Row> rows,
                                        Function<SessionComparisonService.Row, String> value) {
        return new CompareMetric(name, rows.stream().map(value).toList());
    }

    private static String countRate(int count, Double rate) {
        return count + (rate == null ? "" : " · " + decimal(rate) + "/min");
    }

    @Override
    public void close() {
        closed = true;
        storage.close();
    }
}
