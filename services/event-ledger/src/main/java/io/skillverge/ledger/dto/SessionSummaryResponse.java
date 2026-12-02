package io.skillverge.ledger.dto;

import java.time.Instant;

public record SessionSummaryResponse(
    String sessionId,
    String participantPseudonym,
    String challengeFamily,
    String challengeVariant,
    String challengeVersion,
    long scenarioSeed,
    long eventCount,
    Instant lastEventTimestamp,
    long infrastructureFailureCount
) {}
