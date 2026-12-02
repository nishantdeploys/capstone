package io.skillverge.gateway.service;

import io.skillverge.gateway.client.LedgerClient;
import io.skillverge.gateway.client.ScenarioClient;
import io.skillverge.gateway.dto.CreateSessionRequest;
import io.skillverge.gateway.dto.GatewaySessionResponse;
import io.skillverge.gateway.model.GatewaySession;
import io.skillverge.gateway.repository.GatewaySessionRepository;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Duration;
import java.time.Instant;
import java.util.*;

@Service
public class GatewayService {

    private static final int DEFAULT_MAX_REQUESTS = 120;

    private final GatewaySessionRepository sessionRepository;
    private final ScenarioClient scenarioClient;
    private final LedgerClient ledgerClient;
    private final HeaderSanitizer headerSanitizer;

    public GatewayService(
        GatewaySessionRepository sessionRepository,
        ScenarioClient scenarioClient,
        LedgerClient ledgerClient,
        HeaderSanitizer headerSanitizer
    ) {
        this.sessionRepository = sessionRepository;
        this.scenarioClient = scenarioClient;
        this.ledgerClient = ledgerClient;
        this.headerSanitizer = headerSanitizer;
    }

    @Transactional
    public GatewaySessionResponse createSession(CreateSessionRequest req) {
        String sessionId = (req.sessionId() == null || req.sessionId().isBlank())
            ? "sess-" + UUID.randomUUID().toString().substring(0, 8)
            : req.sessionId().trim();

        Map<String, Object> scenarioPayload = new LinkedHashMap<>();
        scenarioPayload.put("sessionId", sessionId);
        scenarioPayload.put("participantPseudonym", req.participantPseudonym());
        scenarioPayload.put("challengeFamily", req.challengeFamily());
        scenarioPayload.put("challengeVariant", req.challengeVariant());
        scenarioPayload.put("scenarioSeed", req.scenarioSeed() != null ? req.scenarioSeed() : 42L);

        Map<String, Object> createdScenario = scenarioClient.createScenarioSession(scenarioPayload);

        GatewaySession gs = new GatewaySession();
        gs.setSessionId(String.valueOf(createdScenario.get("sessionId")));
        gs.setParticipantPseudonym(String.valueOf(createdScenario.get("participantPseudonym")));
        gs.setChallengeFamily(String.valueOf(createdScenario.get("challengeFamily")));
        gs.setChallengeVariant(String.valueOf(createdScenario.get("challengeVariant")));
        gs.setChallengeVersion(String.valueOf(createdScenario.get("challengeVersion")));
        gs.setScenarioSeed(((Number) createdScenario.get("scenarioSeed")).longValue());
        gs.setToleranceWindowMs(((Number) createdScenario.get("toleranceWindowMs")).longValue());
        gs.setRequestCount(0);
        gs.setMaxRequests(DEFAULT_MAX_REQUESTS);
        gs.setStartedAt(Instant.now());

        GatewaySession saved = sessionRepository.save(gs);

        Map<String, Object> initEvent = buildBaseEvent(saved, "GATEWAY", 0L);
        initEvent.put("method", "INIT");
        initEvent.put("normalizedPath", "/gw/v1/sessions/" + saved.getSessionId());
        initEvent.put("approvedHeaders", Map.of());
        initEvent.put("payloadLength", 0);
        initEvent.put("payloadMetadata", Map.of());
        initEvent.put("statusCode", 201);
        initEvent.put("responseHeaders", Map.of());
        initEvent.put("connectionOutcome", "SESSION_INITIALIZED");
        initEvent.put("injectedCondition", "NONE");
        initEvent.put("stateBefore", Map.of());
        initEvent.put("stateAfter", createdScenario.getOrDefault("state", Map.of()));
        initEvent.put("logicalOperationId", "op-session-init");
        initEvent.put("resourceIds", List.of());
        initEvent.put("expectedTransition", "SESSION_READY");
        initEvent.put("infrastructureFailureFlag", false);
        ledgerClient.appendEvent(initEvent);

        return toDto(saved);
    }

    @Transactional(readOnly = true)
    public List<GatewaySessionResponse> listSessions() {
        return sessionRepository.findTop50ByOrderByStartedAtDesc().stream()
            .map(this::toDto)
            .toList();
    }

    @Transactional(readOnly = true)
    public GatewaySessionResponse getSession(String sessionId) {
        return sessionRepository.findById(sessionId)
            .map(this::toDto)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Session not found: " + sessionId));
    }

    @Transactional
    @SuppressWarnings("unchecked")
    public ResponseEntity<Object> proxyRequest(
        String sessionId,
        String method,
        String subPath,
        Map<String, String> rawHeaders,
        String body,
        Long simulatedClockOverrideMs
    ) {
        GatewaySession session = sessionRepository.findById(sessionId)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Session not found: " + sessionId));

        if (session.getRequestCount() >= session.getMaxRequests()) {
            return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                .body(Map.of("error", "Session gateway quota exceeded", "maxRequests", session.getMaxRequests()));
        }

        session.setRequestCount(session.getRequestCount() + 1);
        sessionRepository.save(session);

        String normalizedPath = subPath.startsWith("/") ? subPath : "/" + subPath;
        Map<String, String> approvedHeaders = headerSanitizer.sanitizeRequestHeaders(rawHeaders);

        long simulatedClockMs = simulatedClockOverrideMs != null
            ? simulatedClockOverrideMs
            : resolveSimulatedClockMs(session, rawHeaders);

        Map<String, Object> executeReq = new LinkedHashMap<>();
        executeReq.put("method", method);
        executeReq.put("path", normalizedPath);
        executeReq.put("headers", rawHeaders != null ? rawHeaders : Map.of());
        executeReq.put("body", body);
        executeReq.put("simulatedClockMs", simulatedClockMs);

        Map<String, Object> scenarioResult;
        try {
            scenarioResult = scenarioClient.execute(sessionId, executeReq);
        } catch (Exception ex) {
            recordInfrastructureFailure(session, method, normalizedPath, approvedHeaders, body, simulatedClockMs, ex.getMessage());
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .header("X-SkillVerge-Infra-Failure", "true")
                .body(Map.of("error", "Scenario service unavailable (marked as infrastructure failure, not participant error)"));
        }

        String directive = String.valueOf(scenarioResult.getOrDefault("gatewayDirective", "DELIVER"));
        int statusCode = ((Number) scenarioResult.get("statusCode")).intValue();
        Map<String, String> respHeaders = (Map<String, String>) scenarioResult.getOrDefault("responseHeaders", Map.of());
        String injectedCondition = String.valueOf(scenarioResult.getOrDefault("injectedCondition", "NONE"));
        String connectionOutcome = String.valueOf(scenarioResult.getOrDefault("connectionOutcome", "DELIVERED"));

        Map<String, Object> ledgerEvent = buildBaseEvent(session, "SCENARIO_ENGINE", simulatedClockMs);
        ledgerEvent.put("method", method);
        ledgerEvent.put("normalizedPath", normalizedPath);
        ledgerEvent.put("approvedHeaders", approvedHeaders);
        ledgerEvent.put("payloadLength", body == null ? 0 : body.length());
        ledgerEvent.put("payloadMetadata", headerSanitizer.safePayloadMetadata(body));
        ledgerEvent.put("statusCode", statusCode);
        ledgerEvent.put("responseHeaders", respHeaders);
        ledgerEvent.put("connectionOutcome", connectionOutcome);
        ledgerEvent.put("injectedCondition", injectedCondition);
        ledgerEvent.put("stateBefore", scenarioResult.getOrDefault("stateBefore", Map.of()));
        ledgerEvent.put("stateAfter", scenarioResult.getOrDefault("stateAfter", Map.of()));
        ledgerEvent.put("logicalOperationId", scenarioResult.get("logicalOperationId"));
        ledgerEvent.put("resourceIds", scenarioResult.getOrDefault("resourceIds", List.of()));
        ledgerEvent.put("expectedTransition", scenarioResult.get("expectedTransition"));
        ledgerEvent.put("infrastructureFailureFlag", false);
        ledgerClient.appendEvent(ledgerEvent);

        if ("WITHHOLD_RESPONSE".equals(directive)) {
            return ResponseEntity.status(HttpStatus.GATEWAY_TIMEOUT)
                .header("X-SkillVerge-Fault", injectedCondition)
                .body(Map.of(
                    "error", "Gateway timeout: upstream response was lost after request transmission",
                    "injectedFault", injectedCondition
                ));
        }

        HttpHeaders outHeaders = new HttpHeaders();
        respHeaders.forEach(outHeaders::add);
        outHeaders.add("X-SkillVerge-Session", sessionId);
        return ResponseEntity.status(statusCode)
            .headers(outHeaders)
            .body(scenarioResult.get("responseBody"));
    }

    private void recordInfrastructureFailure(
        GatewaySession session,
        String method,
        String normalizedPath,
        Map<String, String> approvedHeaders,
        String body,
        long simulatedClockMs,
        String reason
    ) {
        try {
            Map<String, Object> infraEvent = buildBaseEvent(session, "INFRASTRUCTURE", simulatedClockMs);
            infraEvent.put("method", method);
            infraEvent.put("normalizedPath", normalizedPath);
            infraEvent.put("approvedHeaders", approvedHeaders);
            infraEvent.put("payloadLength", body == null ? 0 : body.length());
            infraEvent.put("payloadMetadata", headerSanitizer.safePayloadMetadata(body));
            infraEvent.put("statusCode", 503);
            infraEvent.put("responseHeaders", Map.of());
            infraEvent.put("connectionOutcome", "INFRASTRUCTURE_UNAVAILABLE");
            infraEvent.put("injectedCondition", "NONE");
            infraEvent.put("stateBefore", Map.of());
            infraEvent.put("stateAfter", Map.of("infraError", reason == null ? "unknown" : reason));
            infraEvent.put("logicalOperationId", "op-infra-failure");
            infraEvent.put("resourceIds", List.of());
            infraEvent.put("expectedTransition", "INVALIDATE_AFFECTED_CHECK");
            infraEvent.put("infrastructureFailureFlag", true);
            ledgerClient.appendEvent(infraEvent);
        } catch (Exception ignored) {
        }
    }

    private long resolveSimulatedClockMs(GatewaySession session, Map<String, String> rawHeaders) {
        if (rawHeaders != null) {
            for (Map.Entry<String, String> e : rawHeaders.entrySet()) {
                if (e.getKey() != null && e.getKey().equalsIgnoreCase("X-Simulated-Clock-Ms")) {
                    try {
                        return Long.parseLong(e.getValue().trim());
                    } catch (NumberFormatException ignored) {
                    }
                }
            }
        }
        return Math.max(0L, Duration.between(session.getStartedAt(), Instant.now()).toMillis());
    }

    private Map<String, Object> buildBaseEvent(GatewaySession s, String sourceComponent, long simulatedClockMs) {
        Map<String, Object> event = new LinkedHashMap<>();
        event.put("sessionId", s.getSessionId());
        event.put("participantPseudonym", s.getParticipantPseudonym());
        event.put("challengeFamily", s.getChallengeFamily());
        event.put("challengeVariant", s.getChallengeVariant());
        event.put("challengeVersion", s.getChallengeVersion());
        event.put("scenarioSeed", s.getScenarioSeed());
        event.put("sourceComponent", sourceComponent);
        event.put("simulatedClockMs", simulatedClockMs);
        event.put("toleranceWindowMs", s.getToleranceWindowMs());
        return event;
    }

    private GatewaySessionResponse toDto(GatewaySession s) {
        return new GatewaySessionResponse(
            s.getSessionId(),
            s.getParticipantPseudonym(),
            s.getChallengeFamily(),
            s.getChallengeVariant(),
            s.getChallengeVersion(),
            s.getScenarioSeed(),
            s.getToleranceWindowMs(),
            s.getRequestCount(),
            s.getMaxRequests(),
            "/gw/v1/sessions/" + s.getSessionId(),
            s.getStartedAt()
        );
    }
}
