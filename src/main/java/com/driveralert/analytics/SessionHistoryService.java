package com.driveralert.analytics;

import com.driveralert.storage.AtomicFiles;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class SessionHistoryService implements AutoCloseable {
    private final SessionRepository repository;
    private final Path preference;
    private final ExecutorService storage = Executors.newSingleThreadExecutor(task -> {
        Thread worker = new Thread(task, "driveralert-history");
        // Finish accepted writes on exit. No JavaFX call waits on this worker.
        worker.setDaemon(false);
        return worker;
    });
    private volatile boolean automatic;

    @FunctionalInterface
    public interface Operation<T> {
        T run() throws IOException;
    }

    public SessionHistoryService(SessionRepository repository, Path preference) {
        this.repository = repository;
        this.preference = preference;
    }

    public CompletableFuture<Boolean> initialize() {
        return submit(() -> {
            automatic = Files.isRegularFile(preference, LinkOption.NOFOLLOW_LINKS)
                    && Files.size(preference) <= 5
                    && Files.readString(preference, StandardCharsets.UTF_8).equals("true");
            return automatic;
        });
    }

    public CompletableFuture<Boolean> setAutomatic(boolean enabled) {
        return submit(() -> {
            Files.createDirectories(preference.getParent());
            AtomicFiles.write(preference, true, stream ->
                    stream.write(Boolean.toString(enabled).getBytes(StandardCharsets.UTF_8)));
            automatic = enabled;
            return enabled;
        });
    }

    public boolean automatic() { return automatic; }

    public CompletableFuture<SessionRepository.History> load() {
        return submit(repository::load);
    }

    public CompletableFuture<Void> save(SessionRecord record) {
        return submit(() -> {
            repository.save(record);
            return null;
        });
    }

    public CompletableFuture<Void> saveAutomatically(SessionRecord record) {
        if (!automatic || record.completion() == SessionRecord.Completion.FAILED) {
            return CompletableFuture.completedFuture(null);
        }
        return save(record);
    }

    public CompletableFuture<Void> delete(UUID id) {
        return submit(() -> {
            repository.delete(id);
            return null;
        });
    }

    public CompletableFuture<Integer> clear() {
        return submit(repository::clear);
    }

    public <T> CompletableFuture<T> submit(Operation<T> operation) {
        var result = new CompletableFuture<T>();
        try {
            storage.execute(() -> {
                try {
                    result.complete(operation.run());
                } catch (IOException | RuntimeException e) {
                    result.completeExceptionally(e);
                }
            });
        } catch (java.util.concurrent.RejectedExecutionException e) {
            result.completeExceptionally(e);
        }
        return result;
    }

    @Override
    public void close() {
        storage.shutdown();
    }
}
