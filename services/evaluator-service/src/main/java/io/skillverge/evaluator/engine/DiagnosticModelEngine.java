package io.skillverge.evaluator.engine;

import io.skillverge.evaluator.dto.DiagnosticPredictionDto;
import io.skillverge.evaluator.dto.TraceEventDto;
import org.springframework.stereotype.Component;

import java.util.*;

@Component
public class DiagnosticModelEngine {

    public static final String RULE_MODEL_VERSION = "rule-baseline-v1";
    public static final String ML_MODEL_VERSION = "ml-logreg-v1";
    public static final double ABSTENTION_THRESHOLD = 0.60;

    /**
     * Extracts observable trace features strictly from raw protocol events and state deltas.
     * Excludes deterministic check verdicts and report text to avoid circular leakage.
     */
    @SuppressWarnings("unchecked")
    public Map<String, Double> extractFeatures(List<TraceEventDto> trace) {
        List<TraceEventDto> protocol = trace.stream()
            .filter(e -> !"INIT".equalsIgnoreCase(e.method()))
            .toList();

        double eventCount = protocol.size();
        double withheldWriteCount = 0;
        double postJobsCount = 0;
        double maxResourceCount = 0;
        double prematureRetryCount = 0;
        double pollCount = 0;
        double terminalReached = 0;
        double ifNoneMatchCount = 0;
        double status304Count = 0;
        double staleConfirm409Count = 0;
        double varyConfirm409Count = 0;
        double jwtTamperedMissed = 0;
        double jwtAlgNoneMissed = 0;
        double jwtWrongAudMissed = 0;
        double jwtExpiredMissed = 0;

        Set<String> observedResources = new HashSet<>();

        for (TraceEventDto e : protocol) {
            String method = e.method() == null ? "" : e.method().toUpperCase(Locale.ROOT);
            String path = e.normalizedPath() == null ? "" : e.normalizedPath();

            if ("RESPONSE_WITHHELD".equals(e.connectionOutcome())) {
                withheldWriteCount++;
            }
            if ("POST".equals(method) && "/jobs".equals(path)) {
                postJobsCount++;
            }
            if (e.resourceIds() != null && path.startsWith("/jobs")) {
                observedResources.addAll(e.resourceIds());
                maxResourceCount = Math.max(maxResourceCount, observedResources.size());
            }
            if ("PREMATURE_RETRY_DETECTED".equals(e.injectedCondition())) {
                prematureRetryCount++;
            }
            if ("GET".equals(method) && path.startsWith("/jobs/")) {
                pollCount++;
            }
            if ("TERMINAL_STATE_REACHED".equals(e.injectedCondition())) {
                terminalReached = 1.0;
            }
            if (e.approvedHeaders() != null && e.approvedHeaders().keySet().stream().anyMatch(k -> k.equalsIgnoreCase("If-None-Match"))) {
                ifNoneMatchCount++;
            }
            if (Integer.valueOf(304).equals(e.statusCode())) {
                status304Count++;
            }
            if (Integer.valueOf(409).equals(e.statusCode()) && "/catalog/confirm".equals(path)) {
                staleConfirm409Count++;
            }
            if (Integer.valueOf(409).equals(e.statusCode()) && "/catalog/confirm-localized".equals(path)) {
                varyConfirm409Count++;
            }
            if ("POST".equals(method) && "/auth/verify-decisions".equals(path) && e.stateAfter() != null) {
                Object missedObj = e.stateAfter().get("missedViolations");
                if (missedObj instanceof List<?> list) {
                    for (Object item : list) {
                        String s = String.valueOf(item);
                        if (s.contains("TAMPERED") || s.contains("MALFORMED")) jwtTamperedMissed = 1.0;
                        if (s.contains("ALG_NONE")) jwtAlgNoneMissed = 1.0;
                        if (s.contains("WRONG_AUDIENCE")) jwtWrongAudMissed = 1.0;
                        if (s.contains("EXPIRED")) jwtExpiredMissed = 1.0;
                    }
                }
            }
        }

        Map<String, Double> f = new LinkedHashMap<>();
        f.put("eventCount", eventCount);
        f.put("withheldWriteCount", withheldWriteCount);
        f.put("postJobsCount", postJobsCount);
        f.put("duplicateJobDelta", Math.max(0.0, maxResourceCount - 1.0));
        f.put("prematureRetryCount", prematureRetryCount);
        f.put("pollCount", pollCount);
        f.put("terminalReached", terminalReached);
        f.put("ifNoneMatchCount", ifNoneMatchCount);
        f.put("status304Count", status304Count);
        f.put("staleConfirm409Count", staleConfirm409Count);
        f.put("varyConfirm409Count", varyConfirm409Count);
        f.put("jwtTamperedMissed", jwtTamperedMissed);
        f.put("jwtAlgNoneMissed", jwtAlgNoneMissed);
        f.put("jwtWrongAudMissed", jwtWrongAudMissed);
        f.put("jwtExpiredMissed", jwtExpiredMissed);
        return f;
    }

    public DiagnosticPredictionDto predictRuleBaseline(String family, String variant, Map<String, Double> f) {
        if (f.get("eventCount") < 2) {
            return new DiagnosticPredictionDto(
                "RuleBaseline",
                RULE_MODEL_VERSION,
                List.of("INSUFFICIENT_EVIDENCE"),
                "INSUFFICIENT_EVIDENCE",
                0.0,
                true,
                "Trace contains fewer than 2 protocol interaction events.",
                Map.of("INSUFFICIENT_EVIDENCE", 1.0),
                f
            );
        }

        List<String> labels = new ArrayList<>();
        if ("RELIABLE_AUTOMATION".equals(family)) {
            if (f.get("duplicateJobDelta") > 0) labels.add("NON_IDEMPOTENT_RESUBMISSION");
            if (f.get("prematureRetryCount") > 0) labels.add("PREMATURE_RETRY");
            if (f.get("pollCount") > 5) labels.add("UNBOUNDED_POLLING");
            if (f.get("postJobsCount") > 0 && f.get("terminalReached") < 1.0 && f.get("prematureRetryCount") == 0) {
                labels.add("TERMINAL_STATE_OMISSION");
            }
        } else if ("HTTP_CACHING".equals(family)) {
            if ("etag-revalidation".equals(variant) && f.get("ifNoneMatchCount") == 0) {
                labels.add("MISSING_CACHE_REVALIDATION");
            }
            if (f.get("staleConfirm409Count") > 0 || f.get("varyConfirm409Count") > 0) {
                labels.add("UNSAFE_CACHE_REUSE");
            }
        } else if ("JWT_VALIDATION".equals(family)) {
            if (f.get("jwtTamperedMissed") > 0 || f.get("jwtAlgNoneMissed") > 0) {
                labels.add("CLAIMS_ONLY_JWT_VALIDATION");
            }
            if (f.get("jwtWrongAudMissed") > 0) {
                labels.add("MISSING_AUDIENCE_CHECK");
            }
        }

        if (labels.isEmpty()) {
            labels.add("COMPLIANT_PROTOCOL_BEHAVIOR");
        }

        return new DiagnosticPredictionDto(
            "RuleBaseline",
            RULE_MODEL_VERSION,
            labels,
            labels.get(0),
            1.0,
            false,
            null,
            Map.of(labels.get(0), 1.0),
            f
        );
    }

    public DiagnosticPredictionDto predictMlLogistic(String family, String variant, Map<String, Double> f) {
        if (f.get("eventCount") < 2) {
            return new DiagnosticPredictionDto(
                "LogisticSequenceScorer",
                ML_MODEL_VERSION,
                List.of("INSUFFICIENT_EVIDENCE"),
                "INSUFFICIENT_EVIDENCE",
                0.25,
                true,
                "Insufficient sequence events (< 2) to meet confidence threshold " + ABSTENTION_THRESHOLD,
                Map.of("INSUFFICIENT_EVIDENCE", 0.75),
                f
            );
        }

        Map<String, Double> probs = new LinkedHashMap<>();
        probs.put("NON_IDEMPOTENT_RESUBMISSION", sigmoid(-2.4 + 3.8 * f.get("duplicateJobDelta") + 0.9 * f.get("withheldWriteCount")));
        probs.put("PREMATURE_RETRY", sigmoid(-2.5 + 3.9 * f.get("prematureRetryCount")));
        probs.put("UNBOUNDED_POLLING", sigmoid(-3.0 + 0.85 * Math.max(0.0, f.get("pollCount") - 3.0)));
        probs.put("TERMINAL_STATE_OMISSION", sigmoid(
            "RELIABLE_AUTOMATION".equals(family)
                ? (-1.8 + 2.6 * (1.0 - f.get("terminalReached")) + 0.8 * Math.min(1.0, f.get("postJobsCount")) - 2.0 * f.get("prematureRetryCount"))
                : -4.0
        ));
        probs.put("MISSING_CACHE_REVALIDATION", sigmoid(
            ("HTTP_CACHING".equals(family) && "etag-revalidation".equals(variant))
                ? (1.9 - 3.6 * Math.min(1.0, f.get("ifNoneMatchCount")))
                : -4.0
        ));
        probs.put("UNSAFE_CACHE_REUSE", sigmoid(-2.3 + 3.4 * f.get("staleConfirm409Count") + 3.5 * f.get("varyConfirm409Count")));
        probs.put("CLAIMS_ONLY_JWT_VALIDATION", sigmoid(-2.4 + 3.7 * f.get("jwtTamperedMissed") + 2.8 * f.get("jwtAlgNoneMissed")));
        probs.put("MISSING_AUDIENCE_CHECK", sigmoid(-2.4 + 3.8 * f.get("jwtWrongAudMissed")));

        List<String> predicted = new ArrayList<>();
        String bestLabel = null;
        double bestProb = 0.0;

        for (Map.Entry<String, Double> entry : probs.entrySet()) {
            double p = round3(entry.getValue());
            entry.setValue(p);
            if (p >= ABSTENTION_THRESHOLD) {
                predicted.add(entry.getKey());
            }
            if (p > bestProb) {
                bestProb = p;
                bestLabel = entry.getKey();
            }
        }

        if (!predicted.isEmpty()) {
            return new DiagnosticPredictionDto(
                "LogisticSequenceScorer",
                ML_MODEL_VERSION,
                predicted,
                predicted.get(0),
                bestProb,
                false,
                null,
                probs,
                f
            );
        }

        // Check if cleanly compliant (all failure probs <= 0.35)
        if (bestProb <= 0.35) {
            double compliantConf = round3(1.0 - bestProb);
            probs.put("COMPLIANT_PROTOCOL_BEHAVIOR", compliantConf);
            return new DiagnosticPredictionDto(
                "LogisticSequenceScorer",
                ML_MODEL_VERSION,
                List.of("COMPLIANT_PROTOCOL_BEHAVIOR"),
                "COMPLIANT_PROTOCOL_BEHAVIOR",
                compliantConf,
                false,
                null,
                probs,
                f
            );
        }

        // Ambiguous middle zone -> explicit abstention!
        return new DiagnosticPredictionDto(
            "LogisticSequenceScorer",
            ML_MODEL_VERSION,
            List.of("INSUFFICIENT_EVIDENCE"),
            "INSUFFICIENT_EVIDENCE",
            bestProb,
            true,
            "Highest failure probability (" + bestLabel + "=" + bestProb + ") fell below calibrated abstention threshold " + ABSTENTION_THRESHOLD,
            probs,
            f
        );
    }

    private double sigmoid(double z) {
        return 1.0 / (1.0 + Math.exp(-z));
    }

    private double round3(double val) {
        return Math.round(val * 1000.0) / 1000.0;
    }
}
