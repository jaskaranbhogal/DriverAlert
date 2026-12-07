package com.driveralert.util;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ModelLoaderTest {
    @TempDir Path directory;

    @ParameterizedTest
    @CsvSource({"FACE,haarcascade_frontalface_alt2.xml", "LANDMARKS,lbfmodel.yaml"})
    void missingModelsReportTheExpectedPathAndSetupCommand(ModelLoader.Model model, String filename) {
        Path configuredPath = directory.resolve("unused").resolve("..");
        IOException failure = assertThrows(IOException.class, () -> ModelLoader.verify(configuredPath, model));

        assertTrue(failure.getMessage().contains(directory.resolve(filename).toString()));
        assertTrue(failure.getMessage().contains("./scripts/download-models.sh"));
    }

    @Test
    void rejectsDirectoryInsteadOfFile() throws IOException {
        Files.createDirectory(directory.resolve("lbfmodel.yaml"));

        IOException failure = assertThrows(IOException.class,
                () -> ModelLoader.verify(directory, ModelLoader.Model.LANDMARKS));

        assertTrue(failure.getMessage().contains("missing or unreadable"));
    }

    @Test
    void rejectsHtmlAndPartialDownloads() throws IOException {
        Files.writeString(directory.resolve("haarcascade_frontalface_alt2.xml"), "<html>Not found</html>");
        Files.writeString(directory.resolve("lbfmodel.yaml"), "%YAML:1.0\n---\nstages_n: 5\n");

        Files.writeString(directory.resolve("face_detection_yunet_2023mar.onnx"), "bad model");
        Files.writeString(directory.resolve("face_landmarks.onnx"), "bad model");
        Files.writeString(directory.resolve("yolox_nano.onnx"), "bad model");
        for (var model : ModelLoader.Model.values()) {
            IOException failure = assertThrows(IOException.class, () -> ModelLoader.verify(directory, model));
            assertTrue(failure.getMessage().contains("failed SHA-256 verification"));
        }
    }
}
