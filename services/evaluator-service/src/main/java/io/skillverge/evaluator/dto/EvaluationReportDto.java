package io.skillverge.evaluator.dto;

import java.time.Instant;
import java.util.List;

public record EvaluationReportDto(
    String sessionId,
    String participantPseudonym,
    String challengeFamily,
    String challengeVariant,
    String challengeVersion,
    long scenarioSeed,
    double deterministicScore,
    int checksPassed,
    int checksTotal,
    boolean infrastructureInvalidated,
    List<DeterministicCheckDto> deterministicChecks,
    DiagnosticPredictionDto ruleBaseline,
    DiagnosticPredictionDto mlDiagnostic,
    List<EvidenceClaimDto> evidenceClaims,
    String claimBoundaryNotice,
    Instant evaluatedAt
) {}
