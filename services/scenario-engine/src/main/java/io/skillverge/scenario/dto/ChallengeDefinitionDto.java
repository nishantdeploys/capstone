package io.skillverge.scenario.dto;

import java.util.List;

public record ChallengeDefinitionDto(
    String family,
    String variant,
    String version,
    String title,
    String standardReference,
    String description,
    List<String> injectedConditions,
    List<String> endpoints
) {}
