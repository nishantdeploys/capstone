package io.skillverge.evaluator.dto;

import java.util.List;

public record DeterministicCheckDto(
    String checkId,
    String result,
    String ruleVersion,
    List<String> supportingEventCodes,
    String observedFact,
    boolean infrastructureFailureFlag
) {}
