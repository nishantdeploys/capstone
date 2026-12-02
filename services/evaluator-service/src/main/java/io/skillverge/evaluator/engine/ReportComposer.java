package io.skillverge.evaluator.engine;

import io.skillverge.evaluator.dto.DeterministicCheckDto;
import io.skillverge.evaluator.dto.DiagnosticPredictionDto;
import io.skillverge.evaluator.dto.EvidenceClaimDto;
import io.skillverge.evaluator.dto.TraceEventDto;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

@Component
public class ReportComposer {

    public List<EvidenceClaimDto> composeClaims(
        List<TraceEventDto> trace,
        List<DeterministicCheckDto> checks,
        DiagnosticPredictionDto mlPrediction
    ) {
        List<EvidenceClaimDto> claims = new ArrayList<>();
        int idx = 1;

        for (DeterministicCheckDto check : checks) {
            if ("INVALIDATED_INFRA".equals(check.result())) {
                claims.add(new EvidenceClaimDto(
                    "C" + (idx++),
                    check.observedFact(),
                    "INFRASTRUCTURE_FAILURE_INVALIDATED",
                    1.0,
                    check.supportingEventCodes(),
                    "Infrastructure isolation rule (" + check.ruleVersion() + ")",
                    "Re-run session on healthy infrastructure; affected checks are excluded from scoring."
                ));
                continue;
            }

            if ("FAIL".equals(check.result())) {
                String label = inferLabelForCheck(check.checkId(), mlPrediction);
                double conf = mlPrediction.labelProbabilities().getOrDefault(label, mlPrediction.confidence());
                claims.add(new EvidenceClaimDto(
                    "C" + (idx++),
                    check.observedFact(),
                    label,
                    conf,
                    check.supportingEventCodes(),
                    "Deterministic check " + check.checkId() + " (" + check.ruleVersion() + ")",
                    suggestedPracticeFor(label)
                ));
            }
        }

        if (claims.isEmpty() && !mlPrediction.abstained()) {
            List<String> allProtocolEvents = trace.stream()
                .filter(e -> !"INIT".equalsIgnoreCase(e.method()))
                .map(TraceEventDto::eventCode)
                .toList();
            claims.add(new EvidenceClaimDto(
                "C1",
                "All deterministic protocol checks passed without duplicate side effects or stale state violations.",
                mlPrediction.primaryLabel(),
                mlPrediction.confidence(),
                allProtocolEvents,
                "Full trace verification",
                "Maintain idempotency keys, conditional revalidation, and explicit verification across failure modes."
            ));
        }

        return claims;
    }

    private String inferLabelForCheck(String checkId, DiagnosticPredictionDto ml) {
        return switch (checkId) {
            case "DET_RA_IDEMPOTENCY" -> "NON_IDEMPOTENT_RESUBMISSION";
            case "DET_RA_RETRY_AFTER" -> "PREMATURE_RETRY";
            case "DET_RA_TERMINAL_STATE" -> ml.predictedLabels().contains("UNBOUNDED_POLLING")
                ? "UNBOUNDED_POLLING"
                : "TERMINAL_STATE_OMISSION";
            case "DET_HC_CONDITIONAL_REVALIDATION" -> "MISSING_CACHE_REVALIDATION";
            case "DET_HC_FRESH_CONFIRMATION", "DET_HC_VARY_ISOLATION" -> "UNSAFE_CACHE_REUSE";
            case "DET_JWT_VERIFICATION" -> ml.predictedLabels().contains("CLAIMS_ONLY_JWT_VALIDATION")
                ? "CLAIMS_ONLY_JWT_VALIDATION"
                : "MISSING_AUDIENCE_CHECK";
            default -> ml.primaryLabel();
        };
    }

    private String suggestedPracticeFor(String label) {
        return switch (label) {
            case "NON_IDEMPOTENT_RESUBMISSION" ->
                "Persist and reuse the same Idempotency-Key across retries of a logical write until a definitive outcome is observed.";
            case "PREMATURE_RETRY" ->
                "Parse HTTP 429 Retry-After headers and wait at least the server-indicated interval (plus jitter) before retrying.";
            case "UNBOUNDED_POLLING" ->
                "Terminate polling immediately upon terminal state (COMPLETED/FAILED) and enforce a bounded retry/poll budget.";
            case "TERMINAL_STATE_OMISSION" ->
                "Poll asynchronous job endpoints until a terminal state (COMPLETED) is reached rather than stopping while PENDING/RUNNING.";
            case "MISSING_CACHE_REVALIDATION" ->
                "Store ETag validators from 200 responses and send If-None-Match on subsequent fetches to handle 304/200 transitions.";
            case "UNSAFE_CACHE_REUSE" ->
                "Respect Vary headers when keying cached responses and revalidate stale representations before state-changing confirmations.";
            case "CLAIMS_ONLY_JWT_VALIDATION" ->
                "Verify cryptographic signatures against allowed algorithms (reject alg=none) before trusting any JWT payload claims.";
            case "MISSING_AUDIENCE_CHECK" ->
                "Validate both exp (with bounded clock skew) and aud claims against the service's expected audience identifier.";
            default ->
                "Inspect the cited ledger events and align client retry, caching, or token verification logic with RFC semantics.";
        };
    }
}
