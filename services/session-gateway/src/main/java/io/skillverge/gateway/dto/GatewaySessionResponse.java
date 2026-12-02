package io.skillverge.gateway.dto;

import java.time.Instant;

public record GatewaySessionResponse(
    String sessionId,
    String participantPseudonym,
    String challengeFamily,
    String challengeVariant,
    String challengeVersion,
    long scenarioSeed,
    long toleranceWindowMs,
    int requestCount,
    int maxRequests,
    String gatewayEndpointPrefix,
    Instant startedAt
) {}
