package io.skillverge.evaluator.dto;

import java.util.Map;

public record EvaluationMetricsSummaryDto(
    long totalEvaluatedSessions,
    long abstainedSessions,
    double abstentionCoverage,
    long annotatedSessionsWithTwoReviewers,
    double exactReviewerAgreementRate,
    double ruleVsMlAgreementRate,
    Map<String, Long> labelDistribution
) {}
