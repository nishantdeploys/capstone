package io.skillverge.gateway.service;

import org.springframework.stereotype.Component;

import java.util.*;

@Component
public class HeaderSanitizer {

    private static final Set<String> ALLOWED_HEADERS = Set.of(
        "idempotency-key",
        "if-none-match",
        "if-modified-since",
        "accept-language",
        "accept",
        "content-type",
        "user-agent",
        "x-request-id",
        "x-simulated-clock-ms"
    );

    private static final Set<String> SENSITIVE_HEADERS = Set.of(
        "authorization",
        "cookie",
        "set-cookie",
        "x-api-key",
        "x-auth-token"
    );

    public Map<String, String> sanitizeRequestHeaders(Map<String, String> rawHeaders) {
        if (rawHeaders == null || rawHeaders.isEmpty()) return Map.of();
        Map<String, String> sanitized = new LinkedHashMap<>();
        for (Map.Entry<String, String> entry : rawHeaders.entrySet()) {
            if (entry.getKey() == null) continue;
            String lower = entry.getKey().toLowerCase(Locale.ROOT);
            if (SENSITIVE_HEADERS.contains(lower)) {
                sanitized.put(entry.getKey(), "[REDACTED]");
            } else if (ALLOWED_HEADERS.contains(lower)) {
                sanitized.put(entry.getKey(), entry.getValue());
            }
        }
        return sanitized;
    }

    public Map<String, Object> safePayloadMetadata(String body) {
        if (body == null || body.isBlank()) {
            return Map.of("present", false);
        }
        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("present", true);
        meta.put("byteLength", body.length());
        meta.put("jsonObject", body.trim().startsWith("{"));
        return meta;
    }
}
