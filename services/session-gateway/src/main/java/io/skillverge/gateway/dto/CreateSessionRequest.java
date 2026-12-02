package io.skillverge.gateway.dto;

import jakarta.validation.constraints.NotBlank;

public record CreateSessionRequest(
    String sessionId,
    @NotBlank String participantPseudonym,
    @NotBlank String challengeFamily,
    @NotBlank String challengeVariant,
    Long scenarioSeed
) {}
