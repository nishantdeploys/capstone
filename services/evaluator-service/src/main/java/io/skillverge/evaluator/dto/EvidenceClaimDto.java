package io.skillverge.evaluator.dto;

import java.util.List;

public record EvidenceClaimDto(
    String claimId,
    String observedResult,
    String diagnosisLabel,
    double confidence,
    List<String> supportingEventCodes,
    String scenarioRule,
    String suggestedPractice
) {}
