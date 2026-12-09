package com.driveralert.storage;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

public final class AtomicFiles {
    @FunctionalInterface
    public interface Writer {
        void write(OutputStream output) throws IOException;
    }

    private AtomicFiles() {}

    public static void write(Path path, boolean replace, Writer writer) throws IOException {
        write(path, replace, false, writer);
    }

    public static void replaceAtomically(Path path, Writer writer) throws IOException {
        write(path, true, true, writer);
    }

    private static void write(Path path, boolean replace, boolean requireAtomic, Writer writer) throws IOException {
        Path target = path.toAbsolutePath().normalize();
        Path staged = Files.createTempFile(target.getParent(), ".driveralert-", ".tmp");
        try {
            try (var output = Files.newOutputStream(staged)) {
                writer.write(output);
            }
            if (replace) {
                try {
                    Files.move(staged, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
                } catch (AtomicMoveNotSupportedException e) {
                    if (requireAtomic) throw e;
                    Files.move(staged, target, StandardCopyOption.REPLACE_EXISTING);
                }
            } else {
                try {
                    Files.createLink(target, staged);
                } catch (UnsupportedOperationException e) {
                    Files.move(staged, target);
                }
            }
        } finally {
            Files.deleteIfExists(staged);
        }
    }
}
