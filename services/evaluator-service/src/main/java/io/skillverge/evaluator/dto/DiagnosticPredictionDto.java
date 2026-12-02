package io.skillverge.evaluator.dto;

import java.util.List;
import java.util.Map;

public record DiagnosticPredictionDto(
    String modelName,
    String modelVersion,
    List<String> predictedLabels,
    String primaryLabel,
    double confidence,
    boolean abstained,
    String abstentionReason,
    Map<String, Double> labelProbabilities,
    Map<String, Double> extractedFeatures
) {}
