package com.driveralert.storage;

import com.driveralert.analytics.SessionRecord;
import com.driveralert.analytics.SessionRepository;
import java.io.IOException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.UUID;

public final class JsonSessionRepository implements SessionRepository {
    private final Path directory;

    public JsonSessionRepository(Path directory) {
        this.directory = directory;
    }

    @Override
    public History load() throws IOException {
        if (Files.notExists(directory)) {
            return new History(java.util.List.of(), 0);
        }
        var sessions = new ArrayList<SessionRecord>();
        int unreadable = 0;
        try (var files = Files.newDirectoryStream(directory, JsonSessionRepository::isSessionFile)) {
            for (Path file : files) {
                try {
                    var record = SessionSerializer.read(file);
                    if (!file.getFileName().equals(filename(record.id()))) {
                        unreadable++;
                    } else {
                        sessions.add(record);
                    }
                } catch (IOException e) {
                    unreadable++;
                }
            }
        }
        sessions.sort(Comparator.comparing((SessionRecord item) -> Instant.parse(item.startedAt())).reversed());
        return new History(sessions, unreadable);
    }

    @Override
    public void save(SessionRecord record) throws IOException {
        SessionValidation.check(record);
        Files.createDirectories(directory);
        Path file = directory.resolve(filename(record.id()));
        try {
            AtomicFiles.write(file, false, stream -> SessionSerializer.write(stream, record));
        } catch (FileAlreadyExistsException e) {
            if (!record.equals(SessionSerializer.read(file))) {
                throw new IOException("A different session already uses this ID.", e);
            }
        }
    }

    @Override
    public void delete(UUID id) throws IOException {
        Files.deleteIfExists(directory.resolve(filename(id)));
    }

    @Override
    public int clear() throws IOException {
        if (Files.notExists(directory)) {
            return 0;
        }
        int deleted = 0;
        try (var files = Files.newDirectoryStream(directory, JsonSessionRepository::isSessionFile)) {
            for (Path file : files) {
                if (Files.deleteIfExists(file)) {
                    deleted++;
                }
            }
        }
        return deleted;
    }

    private static Path filename(UUID id) {
        return Path.of(id.toString() + ".json");
    }

    private static boolean isSessionFile(Path path) {
        return Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS) && path.getFileName().toString()
                .matches("[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}\\.json");
    }
}
