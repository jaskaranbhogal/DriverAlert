package com.driveralert.storage;

import com.driveralert.analytics.SessionRecord;
import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.StreamReadConstraints;
import com.fasterxml.jackson.databind.DeserializationContext;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonSerializer;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.MapperFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializerProvider;
import com.fasterxml.jackson.databind.deser.std.StdScalarDeserializer;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.databind.module.SimpleModule;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.datatype.jdk8.Jdk8Module;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;

public final class SessionSerializer {
    static final int MAX_BYTES = 24 * 1024 * 1024;
    private static final ObjectMapper JSON = mapper();

    private SessionSerializer() {}

    private static ObjectMapper mapper() {
        var module = new SimpleModule();
        var finite = new JsonSerializer<Double>() {
            @Override
            public void serialize(Double value, JsonGenerator output, SerializerProvider provider) throws IOException {
                if (Double.isFinite(value)) {
                    output.writeNumber(value);
                } else {
                    output.writeNull();
                }
            }
        };
        module.addSerializer(Double.class, finite);
        module.addSerializer(double.class, finite);
        module.addDeserializer(double.class, new StdScalarDeserializer<Double>(double.class) {
            @Override
            public Double deserialize(JsonParser parser, DeserializationContext context) throws IOException {
                if (!parser.currentToken().isNumeric() || !Double.isFinite(parser.getDoubleValue())) {
                    return (Double) context.handleUnexpectedToken(double.class, parser);
                }
                return parser.getDoubleValue();
            }

            @Override
            public Double getNullValue(DeserializationContext context) {
                return Double.NaN;
            }
        });
        var mapper = JsonMapper.builder()
                .addModule(new Jdk8Module())
                .addModule(module)
                .enable(JsonParser.Feature.STRICT_DUPLICATE_DETECTION)
                .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
                .enable(DeserializationFeature.FAIL_ON_MISSING_CREATOR_PROPERTIES)
                .enable(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES)
                .enable(DeserializationFeature.FAIL_ON_NUMBERS_FOR_ENUMS)
                .disable(DeserializationFeature.ACCEPT_FLOAT_AS_INT)
                .disable(MapperFeature.ALLOW_COERCION_OF_SCALARS)
                .build();
        mapper.getFactory().setStreamReadConstraints(StreamReadConstraints.builder()
                .maxDocumentLength(MAX_BYTES).maxNestingDepth(24).maxStringLength(512).build());
        return mapper;
    }

    public static SessionRecord read(Path file) throws IOException {
        if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS) || Files.size(file) > MAX_BYTES) {
            throw new IOException("Session file exceeds storage limits or is unavailable.");
        }
        try (InputStream input = Files.newInputStream(file, LinkOption.NOFOLLOW_LINKS)) {
            try {
                var root = JSON.readTree(input);
                if (root == null || !root.path("schemaVersion").isIntegralNumber()
                        || !root.path("schemaVersion").canConvertToInt()
                        || !(root instanceof ObjectNode document)) {
                    throw new IOException("Unsupported session schema version.");
                }
                int version = document.path("schemaVersion").intValue();
                if (version == 1) {
                    document.putNull("distraction");
                    for (var sample : document.path("samples")) {
                        if (sample instanceof ObjectNode point) point.putNull("distraction");
                    }
                }
                if (version == 1 || version == 2) {
                    document.put("schemaVersion", SessionRecord.SCHEMA_VERSION);
                    for (String key : new String[] {"initialConfiguration", "finalConfiguration"}) {
                        if (document.path(key).path("fatigue") instanceof ObjectNode fatigue) {
                            fatigue.put("wideMouthThreshold", 0);
                        }
                    }
                } else if (version != SessionRecord.SCHEMA_VERSION) {
                    throw new IOException("Unsupported session schema version.");
                }
                var result = JSON.treeToValue(document, SessionRecord.class);
                SessionValidation.check(result);
                return result;
            } catch (RuntimeException e) {
                throw new IOException("Invalid session record.", e);
            }
        }
    }

    public static void write(OutputStream output, Object value) throws IOException {
        JSON.writerWithDefaultPrettyPrinter().writeValue(output, value);
    }

    public static <T> T read(InputStream input, Class<T> type) throws IOException {
        return JSON.readValue(input, type);
    }

    public static JsonNode tree(Object value) {
        return JSON.valueToTree(value);
    }

    public static String json(Object value) throws IOException {
        return JSON.writeValueAsString(value);
    }
}
