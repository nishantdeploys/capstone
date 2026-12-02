package io.skillverge.scenario.dto;

import java.time.Instant;
import java.util.Map;

public record ScenarioSessionDto(
    String sessionId,
    String participantPseudonym,
    String challengeFamily,
    String challengeVariant,
    String challengeVersion,
    long scenarioSeed,
    long toleranceWindowMs,
    Map<String, Object> state,
    Instant createdAt
) {}
