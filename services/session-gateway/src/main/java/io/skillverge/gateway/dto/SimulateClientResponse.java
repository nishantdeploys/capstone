package io.skillverge.gateway.dto;

import java.util.List;
import java.util.Map;

public record SimulateClientResponse(
    String sessionId,
    String clientProfile,
    int stepsExecuted,
    List<Map<String, Object>> tracePreview
) {}
