package com.driveralert.util;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Objects;

public final class ModelLoader {
    public enum Model {
        FACE("haarcascade_frontalface_alt2.xml",
                "7b0c967d9abbdfbde025eb9c786947d151b6426040d07a8f9562ed8fd90724b4"),
        LANDMARKS("lbfmodel.yaml",
                "70dd8b1657c42d1595d6bd13d97d932877b3bed54a95d3c4733a0f740d1fd66b");

        private final String filename;
        private final String sha256;

        Model(String filename, String sha256) {
            this.filename = filename;
            this.sha256 = sha256;
        }
    }

    private static String setup() {
        return Boolean.getBoolean("driveralert.bundle")
                ? " Install the verified models using the bundled download-models.sh script. See the packaging guide."
                : " Run ./scripts/download-models.sh from the project root.";
    }

    private ModelLoader() {}

    public static Path verify(Path directory, Model model) throws IOException {
        Objects.requireNonNull(directory, "Model directory is required");
        Path path = directory.toAbsolutePath().normalize().resolve(model.filename);
        if (!Files.isRegularFile(path) || !Files.isReadable(path)) {
            throw new IOException("Model is missing or unreadable: " + path + "." + setup());
        }

        MessageDigest digest;
        try {
            digest = MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is unavailable", e);
        }

        try (var input = new DigestInputStream(Files.newInputStream(path), digest)) {
            input.transferTo(OutputStream.nullOutputStream());
        } catch (IOException e) {
            throw new IOException("Could not read model: " + path + "." + setup(), e);
        }

        if (!model.sha256.equals(HexFormat.of().formatHex(digest.digest()))) {
            throw new IOException("Model failed SHA-256 verification: " + path + "." + setup());
        }
        return path;
    }
}
