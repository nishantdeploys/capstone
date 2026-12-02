package io.skillverge.scenario.engine;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.LinkedHashMap;
import java.util.Map;

public final class StateSnapshotHelper {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private StateSnapshotHelper() {}

    public static Map<String, Object> copyMap(Map<String, Object> source) {
        if (source == null) return new LinkedHashMap<>();
        return MAPPER.convertValue(source, new TypeReference<>() {});
    }

    public static String headerIgnoreCase(Map<String, String> headers, String target) {
        if (headers == null || target == null) return null;
        for (Map.Entry<String, String> entry : headers.entrySet()) {
            if (entry.getKey() != null && entry.getKey().equalsIgnoreCase(target)) {
                return entry.getValue();
            }
        }
        return null;
    }

    public static Map<String, Object> parseJsonObject(String raw) {
        if (raw == null || raw.isBlank()) return Map.of();
        try {
            return MAPPER.readValue(raw, new TypeReference<>() {});
        } catch (Exception e) {
            return Map.of();
        }
    }
}
