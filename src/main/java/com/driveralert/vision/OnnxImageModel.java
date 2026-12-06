package com.driveralert.vision;

import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtException;
import ai.onnxruntime.OrtSession;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.nio.file.Path;
import java.util.Map;

/** One reusable input tensor and one CPU session, owned by its monitoring worker. */
final class OnnxImageModel implements AutoCloseable {
    private final OrtSession session;
    private final OnnxTensor inputTensor;
    private final Map<String, OnnxTensor> inputs;
    private final FloatBuffer pixels;

    OnnxImageModel(Path model, String input, long[] shape) throws IOException {
        int elements = 1;
        for (long dimension : shape) elements *= (int) dimension;
        pixels = ByteBuffer.allocateDirect(elements * Float.BYTES).order(ByteOrder.nativeOrder()).asFloatBuffer();
        try (var options = new OrtSession.SessionOptions()) {
            options.setIntraOpNumThreads(2);
            options.setInterOpNumThreads(1);
            var environment = OrtEnvironment.getEnvironment();
            session = environment.createSession(model.toString(), options);
            try {
                if (!session.getInputNames().contains(input)) throw new IOException("Unexpected model input " + input);
                inputTensor = OnnxTensor.createTensor(environment, pixels, shape);
            } catch (IOException | OrtException | RuntimeException e) {
                session.close();
                throw e;
            }
            inputs = Map.of(input, inputTensor);
        } catch (OrtException e) {
            throw new IOException("Could not initialize " + model.getFileName() + ": " + e.getMessage(), e);
        }
    }

    FloatBuffer pixels() { return pixels; }

    OrtSession.Result run() throws OrtException { return session.run(inputs); }

    static FloatBuffer floats(OrtSession.Result result, String name) {
        var value = result.get(name).orElseThrow(() -> new IllegalStateException("Missing model output " + name));
        if (!(value instanceof OnnxTensor tensor)) throw new IllegalStateException("Expected a float output tensor");
        return tensor.getFloatBuffer();
    }

    @Override public void close() {
        inputTensor.close();
        try {
            session.close();
        } catch (OrtException e) {
            System.getLogger(getClass().getName()).log(System.Logger.Level.WARNING, "Model close failed", e);
        }
    }
}
