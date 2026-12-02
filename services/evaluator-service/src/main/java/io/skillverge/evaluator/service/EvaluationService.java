package io.skillverge.evaluator.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.skillverge.evaluator.client.LedgerTraceClient;
import io.skillverge.evaluator.dto.*;
import io.skillverge.evaluator.engine.DeterministicCheckEngine;
import io.skillverge.evaluator.engine.DiagnosticModelEngine;
import io.skillverge.evaluator.engine.ReportComposer;
import io.skillverge.evaluator.model.EvaluationRecord;
import io.skillverge.evaluator.model.ReviewerAnnotation;
import io.skillverge.evaluator.repository.EvaluationRecordRepository;
import io.skillverge.evaluator.repository.ReviewerAnnotationRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.*;
import java.util.stream.Collectors;

@Service
public class EvaluationService {

    private static final String CLAIM_BOUNDARY_NOTICE =
        "Formative protocol competence assessment only. Measures observable client behavior in seeded scenarios; does not validate personality traits or hiring outcomes.";

    private final LedgerTraceClient ledgerTraceClient;
    private final DeterministicCheckEngine deterministicCheckEngine;
    private final DiagnosticModelEngine diagnosticModelEngine;
    private final ReportComposer reportComposer;
    private final EvaluationRecordRepository recordRepository;
    private final ReviewerAnnotationRepository annotationRepository;
    private final ObjectMapper objectMapper;

    public EvaluationService(
        LedgerTraceClient ledgerTraceClient,
        DeterministicCheckEngine deterministicCheckEngine,
        DiagnosticModelEngine diagnosticModelEngine,
        ReportComposer reportComposer,
        EvaluationRecordRepository recordRepository,
        ReviewerAnnotationRepository annotationRepository,
        ObjectMapper objectMapper
    ) {
        this.ledgerTraceClient = ledgerTraceClient;
        this.deterministicCheckEngine = deterministicCheckEngine;
        this.diagnosticModelEngine = diagnosticModelEngine;
        this.reportComposer = reportComposer;
        this.recordRepository = recordRepository;
        this.annotationRepository = annotationRepository;
        this.objectMapper = objectMapper;
    }

    @Transactional
    public EvaluationReportDto evaluateSession(String sessionId) {
        List<TraceEventDto> trace = ledgerTraceClient.fetchSessionTrace(sessionId);
        if (trace.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "No trace events found in ledger for session: " + sessionId);
        }

        TraceEventDto first = trace.get(0);
        String family = first.challengeFamily();
        String variant = first.challengeVariant();

        List<DeterministicCheckDto> checks = deterministicCheckEngine.evaluate(family, variant, trace);
        boolean infraInvalidated = checks.stream().anyMatch(DeterministicCheckDto::infrastructureFailureFlag);

        int total = checks.size();
        long passed = checks.stream().filter(c -> "PASS".equals(c.result())).count();
        double score = (infraInvalidated || total == 0) ? 0.0 : Math.round(((double) passed / total) * 1000.0) / 10.0;

        Map<String, Double> features = diagnosticModelEngine.extractFeatures(trace);
        DiagnosticPredictionDto ruleBaseline = diagnosticModelEngine.predictRuleBaseline(family, variant, features);
        DiagnosticPredictionDto mlDiagnostic = diagnosticModelEngine.predictMlLogistic(family, variant, features);
        List<EvidenceClaimDto> claims = reportComposer.composeClaims(trace, checks, mlDiagnostic);

        Instant now = Instant.now();
        EvaluationReportDto report = new EvaluationReportDto(
            sessionId,
            first.participantPseudonym(),
            family,
            variant,
            first.challengeVersion(),
            first.scenarioSeed(),
            score,
            (int) passed,
            total,
            infraInvalidated,
            checks,
            ruleBaseline,
            mlDiagnostic,
            claims,
            CLAIM_BOUNDARY_NOTICE,
            now
        );

        EvaluationRecord record = new EvaluationRecord();
        record.setId(UUID.randomUUID());
        record.setSessionId(sessionId);
        record.setParticipantPseudonym(first.participantPseudonym());
        record.setChallengeFamily(family);
        record.setChallengeVariant(variant);
        record.setDeterministicScore(score);
        record.setRuleBaselineLabel(ruleBaseline.primaryLabel());
        record.setMlPrimaryLabel(mlDiagnostic.primaryLabel());
        record.setMlConfidence(mlDiagnostic.confidence());
        record.setMlAbstained(mlDiagnostic.abstained());
        record.setReportJson(serializeReport(report));
        record.setEvaluatedAt(now);
        recordRepository.save(record);

        return report;
    }

    @Transactional(readOnly = true)
    public Optional<EvaluationReportDto> getLatestReport(String sessionId) {
        return recordRepository.findTopBySessionIdOrderByEvaluatedAtDesc(sessionId)
            .map(r -> deserializeReport(r.getReportJson()));
    }

    @Transactional
    public ReviewerAnnotation addAnnotation(String sessionId, CreateAnnotationRequest req) {
        ReviewerAnnotation ann = new ReviewerAnnotation();
        ann.setId(UUID.randomUUID());
        ann.setSessionId(sessionId);
        ann.setReviewerId(req.reviewerId().trim());
        ann.setLabelsCsv(req.labels().stream().map(String::trim).sorted().collect(Collectors.joining(",")));
        ann.setNotes(req.notes());
        ann.setCreatedAt(Instant.now());
        return annotationRepository.save(ann);
    }

    @Transactional(readOnly = true)
    public List<ReviewerAnnotation> getAnnotations(String sessionId) {
        return annotationRepository.findBySessionIdOrderByCreatedAtAsc(sessionId);
    }

    @Transactional(readOnly = true)
    public EvaluationMetricsSummaryDto computeResearchMetrics() {
        List<EvaluationRecord> records = recordRepository.findTop50ByOrderByEvaluatedAtDesc();
        long total = records.size();
        long abstained = records.stream().filter(EvaluationRecord::isMlAbstained).count();
        double coverage = total == 0 ? 1.0 : Math.round(((double) (total - abstained) / total) * 1000.0) / 1000.0;

        long ruleMlAgree = records.stream()
            .filter(r -> Objects.equals(r.getRuleBaselineLabel(), r.getMlPrimaryLabel()))
            .count();
        double ruleVsMl = total == 0 ? 0.0 : Math.round(((double) ruleMlAgree / total) * 1000.0) / 1000.0;

        Map<String, Long> labelDist = records.stream()
            .collect(Collectors.groupingBy(EvaluationRecord::getMlPrimaryLabel, LinkedHashMap::new, Collectors.counting()));

        List<ReviewerAnnotation> allAnns = annotationRepository.findAll();
        Map<String, List<ReviewerAnnotation>> bySession = allAnns.stream()
            .collect(Collectors.groupingBy(ReviewerAnnotation::getSessionId));
        long twoReviewerSessions = 0;
        long exactMatches = 0;
        for (List<ReviewerAnnotation> anns : bySession.values()) {
            Map<String, String> latestByReviewer = new LinkedHashMap<>();
            for (ReviewerAnnotation a : anns) {
                latestByReviewer.put(a.getReviewerId(), a.getLabelsCsv());
            }
            if (latestByReviewer.size() >= 2) {
                twoReviewerSessions++;
                Set<String> distinctSets = new HashSet<>(latestByReviewer.values());
                if (distinctSets.size() == 1) {
                    exactMatches++;
                }
            }
        }
        double reviewerAgreement = twoReviewerSessions == 0
            ? 0.0
            : Math.round(((double) exactMatches / twoReviewerSessions) * 1000.0) / 1000.0;

        return new EvaluationMetricsSummaryDto(
            total,
            abstained,
            coverage,
            twoReviewerSessions,
            reviewerAgreement,
            ruleVsMl,
            labelDist
        );
    }

    private String serializeReport(EvaluationReportDto dto) {
        try {
            return objectMapper.writeValueAsString(dto);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Failed to serialize evaluation report", e);
        }
    }

    private EvaluationReportDto deserializeReport(String json) {
        try {
            return objectMapper.readValue(json, EvaluationReportDto.class);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Failed to deserialize evaluation report", e);
        }
    }
}
