package io.skillverge.ledger.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.util.List;
import java.util.Map;

public record AppendEventRequest(
    @NotBlank String sessionId,
    @NotBlank String participantPseudonym,
    @NotBlank String challengeFamily,
    @NotBlank String challengeVariant,
    @NotBlank String challengeVersion,
    @NotNull Long scenarioSeed,
    @NotBlank String sourceComponent,
    long simulatedClockMs,
    long toleranceWindowMs,
    String method,
    String normalizedPath,
    Map<String, String> approvedHeaders,
    Integer payloadLength,
    Map<String, Object> payloadMetadata,
    Integer statusCode,
    Map<String, String> responseHeaders,
    @NotBlank String connectionOutcome,
    @NotBlank String injectedCondition,
    Map<String, Object> stateBefore,
    Map<String, Object> stateAfter,
    String logicalOperationId,
    List<String> resourceIds,
    String expectedTransition,
    boolean infrastructureFailureFlag
) {}
