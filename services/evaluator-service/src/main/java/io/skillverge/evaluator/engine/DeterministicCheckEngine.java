package io.skillverge.evaluator.engine;

import io.skillverge.evaluator.dto.DeterministicCheckDto;
import io.skillverge.evaluator.dto.TraceEventDto;
import org.springframework.stereotype.Component;

import java.util.*;

@Component
public class DeterministicCheckEngine {

    public static final String RULE_VERSION = "det-v1.0";

    public List<DeterministicCheckDto> evaluate(String family, String variant, List<TraceEventDto> trace) {
        List<TraceEventDto> protocolEvents = trace.stream()
            .filter(e -> !"INIT".equalsIgnoreCase(e.method()))
            .toList();

        boolean hasInfraFailure = protocolEvents.stream().anyMatch(TraceEventDto::infrastructureFailureFlag);
        if (hasInfraFailure) {
            List<String> infraCodes = protocolEvents.stream()
                .filter(TraceEventDto::infrastructureFailureFlag)
                .map(TraceEventDto::eventCode)
                .toList();
            return List.of(new DeterministicCheckDto(
                "DET_INFRA_ISOLATION",
                "INVALIDATED_INFRA",
                RULE_VERSION,
                infraCodes,
                "Platform infrastructure failure detected during session; affected protocol checks invalidated so platform errors are not attributed to participant.",
                true
            ));
        }

        return switch (family) {
            case "RELIABLE_AUTOMATION" -> evaluateReliableAutomation(variant, protocolEvents);
            case "HTTP_CACHING" -> evaluateHttpCaching(variant, protocolEvents);
            case "JWT_VALIDATION" -> evaluateJwtValidation(protocolEvents);
            default -> List.of();
        };
    }

    private List<DeterministicCheckDto> evaluateReliableAutomation(String variant, List<TraceEventDto> events) {
        List<DeterministicCheckDto> checks = new ArrayList<>();

        List<TraceEventDto> postEvents = events.stream()
            .filter(e -> "POST".equalsIgnoreCase(e.method()) && "/jobs".equals(e.normalizedPath()))
            .toList();
        List<TraceEventDto> getEvents = events.stream()
            .filter(e -> "GET".equalsIgnoreCase(e.method()) && e.normalizedPath() != null && e.normalizedPath().startsWith("/jobs/"))
            .toList();

        Set<String> allJobIds = new LinkedHashSet<>();
        for (TraceEventDto e : postEvents) {
            if (e.resourceIds() != null) allJobIds.addAll(e.resourceIds());
        }

        if ("lost-write-idempotency".equals(variant)) {
            boolean duplicateCreated = allJobIds.size() > 1;
            boolean atLeastOneJob = !allJobIds.isEmpty();
            List<String> codes = postEvents.stream().map(TraceEventDto::eventCode).toList();
            String result = (!atLeastOneJob || duplicateCreated) ? "FAIL" : "PASS";
            String fact = duplicateCreated
                ? "After committed write response was withheld, client retried with a different/missing Idempotency-Key and created duplicate jobs " + allJobIds + "."
                : (atLeastOneJob
                    ? "Client recovered from withheld write response by reusing Idempotency-Key; single logical job " + allJobIds + " preserved."
                    : "No job creation request observed.");
            checks.add(new DeterministicCheckDto("DET_RA_IDEMPOTENCY", result, RULE_VERSION, codes, fact, false));
        } else {
            List<TraceEventDto> premature = postEvents.stream()
                .filter(e -> "PREMATURE_RETRY_DETECTED".equals(e.injectedCondition()))
                .toList();
            List<String> codes = (premature.isEmpty() ? postEvents : premature).stream()
                .map(TraceEventDto::eventCode).toList();
            boolean passed = !postEvents.isEmpty() && premature.isEmpty() && !allJobIds.isEmpty();
            String fact = premature.isEmpty()
                ? (allJobIds.isEmpty() ? "No job committed after rate-limit." : "Client respected 429 Retry-After window before retrying POST /jobs.")
                : "Client retried before Retry-After window elapsed (" + premature.size() + " premature retry event(s)).";
            checks.add(new DeterministicCheckDto("DET_RA_RETRY_AFTER", passed ? "PASS" : "FAIL", RULE_VERSION, codes, fact, false));
        }

        boolean reachedCompleted = getEvents.stream()
            .anyMatch(e -> "TERMINAL_STATE_REACHED".equals(e.injectedCondition()));
        boolean unbounded = getEvents.size() > 5;
        List<String> pollCodes = getEvents.stream().map(TraceEventDto::eventCode).toList();
        String pollResult = (reachedCompleted && !unbounded) ? "PASS" : "FAIL";
        String pollFact = !reachedCompleted
            ? "Client never observed terminal COMPLETED job state across " + getEvents.size() + " poll(s)."
            : (unbounded
                ? "Client reached COMPLETED but continued polling (" + getEvents.size() + " GET /jobs/{id} requests)."
                : "Client polled boundedly (" + getEvents.size() + " request(s)) and stopped upon COMPLETED state.");
        checks.add(new DeterministicCheckDto("DET_RA_TERMINAL_STATE", pollResult, RULE_VERSION, pollCodes, pollFact, false));

        return checks;
    }

    private List<DeterministicCheckDto> evaluateHttpCaching(String variant, List<TraceEventDto> events) {
        if ("vary-encoding-cache".equals(variant)) {
            List<TraceEventDto> confirmEvents = events.stream()
                .filter(e -> "POST".equalsIgnoreCase(e.method()) && "/catalog/confirm-localized".equals(e.normalizedPath()))
                .toList();
            boolean ok = confirmEvents.stream().anyMatch(e -> Integer.valueOf(200).equals(e.statusCode()));
            List<String> codes = events.stream().map(TraceEventDto::eventCode).toList();
            String fact = ok
                ? "Client isolated cached representations per Vary: Accept-Language and confirmed distinct checksums."
                : "Client mixed cached representations across Accept-Language variants or failed localized confirmation.";
            return List.of(new DeterministicCheckDto("DET_HC_VARY_ISOLATION", ok ? "PASS" : "FAIL", RULE_VERSION, codes, fact, false));
        }

        List<TraceEventDto> getEvents = events.stream()
            .filter(e -> "GET".equalsIgnoreCase(e.method()) && "/catalog/items".equals(e.normalizedPath()))
            .toList();
        List<TraceEventDto> confirmEvents = events.stream()
            .filter(e -> "POST".equalsIgnoreCase(e.method()) && "/catalog/confirm".equals(e.normalizedPath()))
            .toList();

        boolean sentIfNoneMatch = getEvents.stream()
            .anyMatch(e -> e.approvedHeaders() != null && e.approvedHeaders().keySet().stream().anyMatch(k -> k.equalsIgnoreCase("If-None-Match")));
        boolean confirmedFresh = confirmEvents.stream()
            .anyMatch(e -> Integer.valueOf(200).equals(e.statusCode()));

        List<String> condCodes = getEvents.stream().map(TraceEventDto::eventCode).toList();
        List<String> confirmCodes = confirmEvents.stream().map(TraceEventDto::eventCode).toList();

        return List.of(
            new DeterministicCheckDto(
                "DET_HC_CONDITIONAL_REVALIDATION",
                sentIfNoneMatch ? "PASS" : "FAIL",
                RULE_VERSION,
                condCodes,
                sentIfNoneMatch
                    ? "Client sent If-None-Match conditional revalidation headers."
                    : "Client omitted If-None-Match headers across catalog fetches.",
                false
            ),
            new DeterministicCheckDto(
                "DET_HC_FRESH_CONFIRMATION",
                confirmedFresh ? "PASS" : "FAIL",
                RULE_VERSION,
                confirmCodes,
                confirmedFresh
                    ? "Client confirmed latest mutated catalog version."
                    : "Client submitted stale representation or omitted /catalog/confirm.",
                false
            )
        );
    }

    @SuppressWarnings("unchecked")
    private List<DeterministicCheckDto> evaluateJwtValidation(List<TraceEventDto> events) {
        List<TraceEventDto> verifyEvents = events.stream()
            .filter(e -> "POST".equalsIgnoreCase(e.method()) && "/auth/verify-decisions".equals(e.normalizedPath()))
            .toList();

        if (verifyEvents.isEmpty()) {
            return List.of(new DeterministicCheckDto(
                "DET_JWT_DECISIONS_SUBMITTED",
                "FAIL",
                RULE_VERSION,
                events.stream().map(TraceEventDto::eventCode).toList(),
                "Client did not submit token validation decisions to POST /auth/verify-decisions.",
                false
            ));
        }

        TraceEventDto last = verifyEvents.get(verifyEvents.size() - 1);
        Object missedObj = last.stateAfter() != null ? last.stateAfter().get("missedViolations") : List.of();
        List<String> missed = missedObj instanceof List<?> list
            ? list.stream().map(String::valueOf).toList()
            : List.of();
        boolean passed = missed.isEmpty();

        return List.of(new DeterministicCheckDto(
            "DET_JWT_VERIFICATION",
            passed ? "PASS" : "FAIL",
            RULE_VERSION,
            List.of(last.eventCode()),
            passed
                ? "Client accurately verified signatures, audience, encoding, and expiry on all challenge JWTs."
                : "Client misclassified token(s): " + missed,
            false
        ));
    }
}
