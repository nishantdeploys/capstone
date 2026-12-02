package io.skillverge.scenario.dto;

import java.util.List;
import java.util.Map;

public record ExecuteScenarioResponse(
    int statusCode,
    Map<String, String> responseHeaders,
    Object responseBody,
    String gatewayDirective,
    String connectionOutcome,
    String injectedCondition,
    Map<String, Object> stateBefore,
    Map<String, Object> stateAfter,
    String logicalOperationId,
    List<String> resourceIds,
    String expectedTransition,
    long toleranceWindowMs
) {}
