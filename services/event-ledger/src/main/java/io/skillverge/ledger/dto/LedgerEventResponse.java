package io.skillverge.ledger.dto;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public record LedgerEventResponse(
    UUID id,
    String eventCode,
    String sessionId,
    String participantPseudonym,
    String challengeFamily,
    String challengeVariant,
    String challengeVersion,
    long scenarioSeed,
    String sourceComponent,
    Instant serverTimestamp,
    long monotonicSeq,
    long simulatedClockMs,
    long toleranceWindowMs,
    String method,
    String normalizedPath,
    Map<String, String> approvedHeaders,
    Integer payloadLength,
    Map<String, Object> payloadMetadata,
    Integer statusCode,
    Map<String, String> responseHeaders,
    String connectionOutcome,
    String injectedCondition,
    Map<String, Object> stateBefore,
    Map<String, Object> stateAfter,
    String logicalOperationId,
    List<String> resourceIds,
    String expectedTransition,
    boolean infrastructureFailureFlag
) {}
