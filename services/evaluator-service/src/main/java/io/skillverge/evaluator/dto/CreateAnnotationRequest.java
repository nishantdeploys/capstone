package io.skillverge.evaluator.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import java.util.List;

public record CreateAnnotationRequest(
    @NotBlank String reviewerId,
    @NotEmpty List<String> labels,
    String notes
) {}
