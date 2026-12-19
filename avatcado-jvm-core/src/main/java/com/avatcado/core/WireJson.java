package com.avatcado.core;

import com.fasterxml.jackson.core.*;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Strict, immutable UTF-8 JSON. No user types, polymorphic deserialization or duplicate keys. */
public final class WireJson {
    static final int MAX_PAYLOAD_BYTES = 2 * 1024 * 1024;
    private static final JsonFactory JSON = JsonFactory.builder()
        .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
        .build();
    private WireJson() {}

    /** Reads one complete JSON object, preserving JSON nulls and decimal precision. */
    public static Map<String, Object> readObject(byte[] input) {
        try {
            String text = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(input)).toString();
            try (var parser = JSON.createParser(text)) {
                if (parser.nextToken() != JsonToken.START_OBJECT) throw CoreException.invalidResponse();
                var result = readMap(parser, 0);
                if (parser.nextToken() != null) throw CoreException.invalidResponse();
                return result;
            }
        } catch (IOException | RuntimeException ex) {
            throw CoreException.invalidResponse();
        }
    }

    private static Map<String, Object> readMap(JsonParser parser, int depth) throws IOException {
        var result = new LinkedHashMap<String, Object>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            String key = parser.currentName();
            parser.nextToken();
            result.put(key, read(parser, depth + 1));
        }
        if (parser.currentToken() != JsonToken.END_OBJECT) throw CoreException.invalidResponse();
        return Collections.unmodifiableMap(result);
    }

    private static Object read(JsonParser p, int depth) throws IOException {
        if (depth > 64) throw CoreException.invalidResponse();
        return switch (p.currentToken()) {
            case START_OBJECT -> readMap(p, depth);
            case START_ARRAY -> {
                var values = new ArrayList<>();
                while (p.nextToken() != JsonToken.END_ARRAY) values.add(read(p, depth + 1));
                yield Collections.unmodifiableList(values);
            }
            case VALUE_STRING -> p.getText();
            case VALUE_TRUE -> true;
            case VALUE_FALSE -> false;
            case VALUE_NULL -> null;
            case VALUE_NUMBER_INT -> p.getNumberValue();
            case VALUE_NUMBER_FLOAT -> p.getDecimalValue();
            default -> throw CoreException.invalidResponse();
        };
    }

    /** Encodes the JSON subset used by the API in iteration order. */
    public static byte[] write(Object value) {
        var out = new ByteArrayOutputStream();
        try (var generator = JSON.createGenerator(out)) {
            write(generator, value, 0);
        } catch (IOException e) {
            throw new IllegalArgumentException("Invalid JSON value");
        }
        return out.toByteArray();
    }

    private static void write(JsonGenerator generator, Object value, int depth) throws IOException {
        if (depth > 64) throw new IllegalArgumentException("Maximum JSON depth exceeded");
        if (value == null) generator.writeNull();
        else if (value instanceof String text) generator.writeString(text);
        else if (value instanceof Boolean flag) generator.writeBoolean(flag);
        else if (value instanceof Number n) generator.writeNumber(new BigDecimal(n.toString()));
        else if (value instanceof Map<?, ?> map) {
            generator.writeStartObject();
            for (var entry : map.entrySet()) {
                generator.writeFieldName((String) entry.getKey());
                write(generator, entry.getValue(), depth + 1);
            }
            generator.writeEndObject();
        } else if (value instanceof List<?> list) {
            generator.writeStartArray();
            for (Object element : list) write(generator, element, depth + 1);
            generator.writeEndArray();
        } else throw new IllegalArgumentException("Unsupported JSON value");
    }

    @SuppressWarnings("unchecked")
    static Map<String, Object> object(Object value) {
        if (!(value instanceof Map<?, ?> map)) throw CoreException.invalidResponse();
        return (Map<String, Object>) map;
    }

    static Map<String, String> headers(Map<String, String> headers) {
        var result = new TreeMap<String, String>(String.CASE_INSENSITIVE_ORDER);
        headers.forEach((name, value) -> {
            if (result.put(name.toLowerCase(Locale.ROOT), Objects.requireNonNull(value)) != null)
                throw new IllegalArgumentException("Duplicate HTTP header");
        });
        return Collections.unmodifiableMap(result);
    }
}
