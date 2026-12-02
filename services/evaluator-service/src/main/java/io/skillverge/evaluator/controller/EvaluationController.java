package io.skillverge.evaluator.controller;

import io.skillverge.evaluator.dto.CreateAnnotationRequest;
import io.skillverge.evaluator.dto.EvaluationMetricsSummaryDto;
import io.skillverge.evaluator.dto.EvaluationReportDto;
import io.skillverge.evaluator.model.ReviewerAnnotation;
import io.skillverge.evaluator.service.EvaluationService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/evaluations")
public class EvaluationController {

    private final EvaluationService evaluationService;

    public EvaluationController(EvaluationService evaluationService) {
        this.evaluationService = evaluationService;
    }

    @PostMapping("/sessions/{sessionId}/evaluate")
    public EvaluationReportDto evaluate(@PathVariable String sessionId) {
        return evaluationService.evaluateSession(sessionId);
    }

    @GetMapping("/sessions/{sessionId}")
    public ResponseEntity<EvaluationReportDto> getReport(@PathVariable String sessionId) {
        return evaluationService.getLatestReport(sessionId)
            .map(ResponseEntity::ok)
            .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @PostMapping("/sessions/{sessionId}/annotations")
    public ResponseEntity<ReviewerAnnotation> addAnnotation(
        @PathVariable String sessionId,
        @Valid @RequestBody CreateAnnotationRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED).body(evaluationService.addAnnotation(sessionId, request));
    }

    @GetMapping("/sessions/{sessionId}/annotations")
    public List<ReviewerAnnotation> getAnnotations(@PathVariable String sessionId) {
        return evaluationService.getAnnotations(sessionId);
    }

    @GetMapping("/metrics")
    public EvaluationMetricsSummaryDto metrics() {
        return evaluationService.computeResearchMetrics();
    }
}
