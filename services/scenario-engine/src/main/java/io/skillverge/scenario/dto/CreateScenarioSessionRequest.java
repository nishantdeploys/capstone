package io.skillverge.scenario.dto;

import jakarta.validation.constraints.NotBlank;

public record CreateScenarioSessionRequest(
    String sessionId,
    @NotBlank String participantPseudonym,
    @NotBlank String challengeFamily,
    @NotBlank String challengeVariant,
    Long scenarioSeed
) {}
