package io.skillverge.scenario.dto;

import jakarta.validation.constraints.NotBlank;
import java.util.Map;

public record ExecuteScenarioRequest(
    @NotBlank String method,
    @NotBlank String path,
    Map<String, String> headers,
    String body,
    long simulatedClockMs
) {}
