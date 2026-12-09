package com.driveralert.storage;

import com.driveralert.calibration.CalibrationProfile;
import com.driveralert.model.VisionSettings.Provider;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

public final class CalibrationStore {
    private static final int SCHEMA = 1;
    private static final int MAX_BYTES = 16_384;
    private final Path file;

    public CalibrationStore(Path directory) {
        file = directory.toAbsolutePath().resolve("calibrations.json");
    }

    public record Document(int schemaVersion, List<CalibrationProfile> profiles) {}

    public Map<Provider, CalibrationProfile> load() throws IOException {
        byte[] bytes;
        try {
            var attributes = Files.readAttributes(file, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
            if (!attributes.isRegularFile() || attributes.size() > MAX_BYTES) {
                throw new IOException("Calibration file exceeds storage limits or is unavailable.");
            }
            try (var input = Files.newInputStream(file, LinkOption.NOFOLLOW_LINKS)) {
                bytes = input.readNBytes(MAX_BYTES + 1);
            }
        } catch (NoSuchFileException e) {
            return Map.of();
        }
        if (bytes.length > MAX_BYTES) throw new IOException("Calibration file exceeds storage limits.");
        var document = SessionSerializer.read(new ByteArrayInputStream(bytes), Document.class);
        if (document == null || document.schemaVersion() != SCHEMA || document.profiles() == null) {
            throw new IOException("Unsupported calibration file format.");
        }
        var profiles = new EnumMap<Provider, CalibrationProfile>(Provider.class);
        for (var profile : document.profiles()) {
            if (profile == null || profiles.putIfAbsent(profile.provider(), profile) != null) {
                throw new IOException("Invalid or duplicate calibration provider.");
            }
        }
        return profiles;
    }

    public void save(Map<Provider, CalibrationProfile> profiles) throws IOException {
        Files.createDirectories(file.getParent());
        AtomicFiles.replaceAtomically(file, stream ->
                SessionSerializer.write(stream, new Document(SCHEMA, List.copyOf(profiles.values()))));
    }
}
