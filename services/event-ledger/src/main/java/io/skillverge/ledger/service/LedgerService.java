package io.skillverge.ledger.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.skillverge.ledger.dto.AppendEventRequest;
import io.skillverge.ledger.dto.LedgerEventResponse;
import io.skillverge.ledger.dto.SessionSummaryResponse;
import io.skillverge.ledger.model.LedgerEvent;
import io.skillverge.ledger.model.SessionSequence;
import io.skillverge.ledger.repository.LedgerEventRepository;
import io.skillverge.ledger.repository.SessionSequenceRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.*;

@Service
public class LedgerService {

    private static final Set<String> SENSITIVE_HEADER_KEYS = Set.of(
        "authorization", "cookie", "set-cookie", "x-api-key", "x-auth-token", "proxy-authorization"
    );

    private final LedgerEventRepository eventRepository;
    private final SessionSequenceRepository sequenceRepository;
    private final ObjectMapper objectMapper;

    public LedgerService(
        LedgerEventRepository eventRepository,
        SessionSequenceRepository sequenceRepository,
        ObjectMapper objectMapper
    ) {
        this.eventRepository = eventRepository;
        this.sequenceRepository = sequenceRepository;
        this.objectMapper = objectMapper;
    }

    @Transactional
    public LedgerEventResponse appendEvent(AppendEventRequest req) {
        long seq = allocateNextSequence(req.sessionId());
        Instant now = Instant.now();

        LedgerEvent entity = new LedgerEvent();
        entity.setId(UUID.randomUUID());
        entity.setMonotonicSeq(seq);
        entity.setEventCode("E" + seq);
        entity.setSessionId(req.sessionId());
        entity.setParticipantPseudonym(req.participantPseudonym());
        entity.setChallengeFamily(req.challengeFamily());
        entity.setChallengeVariant(req.challengeVariant());
        entity.setChallengeVersion(req.challengeVersion());
        entity.setScenarioSeed(req.scenarioSeed());
        entity.setSourceComponent(req.sourceComponent());
        entity.setServerTimestamp(now);
        entity.setSimulatedClockMs(req.simulatedClockMs());
        entity.setToleranceWindowMs(req.toleranceWindowMs());
        entity.setMethod(req.method());
        entity.setNormalizedPath(req.normalizedPath());
        entity.setApprovedHeadersJson(toJson(redactHeaders(req.approvedHeaders())));
        entity.setPayloadLength(req.payloadLength());
        entity.setPayloadMetadataJson(toJson(req.payloadMetadata()));
        entity.setStatusCode(req.statusCode());
        entity.setResponseHeadersJson(toJson(redactHeaders(req.responseHeaders())));
        entity.setConnectionOutcome(req.connectionOutcome());
        entity.setInjectedCondition(req.injectedCondition());
        entity.setStateBeforeJson(toJson(req.stateBefore()));
        entity.setStateAfterJson(toJson(req.stateAfter()));
        entity.setLogicalOperationId(req.logicalOperationId());
        entity.setResourceIdsJson(toJson(req.resourceIds()));
        entity.setExpectedTransition(req.expectedTransition());
        entity.setInfrastructureFailureFlag(req.infrastructureFailureFlag());
        entity.setCreatedAt(now);

        LedgerEvent saved = eventRepository.save(entity);
        return toResponse(saved);
    }

    @Transactional(readOnly = true)
    public List<LedgerEventResponse> getSessionEvents(String sessionId) {
        return eventRepository.findBySessionIdOrderByMonotonicSeqAsc(sessionId)
            .stream()
            .map(this::toResponse)
            .toList();
    }

    @Transactional(readOnly = true)
    public Optional<LedgerEventResponse> getSessionEventByCode(String sessionId, String eventCode) {
        return eventRepository.findBySessionIdAndEventCode(sessionId, eventCode).map(this::toResponse);
    }

    @Transactional(readOnly = true)
    public List<SessionSummaryResponse> listSessionSummaries() {
        return eventRepository.findSessionSummaries().stream()
            .map(row -> new SessionSummaryResponse(
                (String) row[0],
                (String) row[1],
                (String) row[2],
                (String) row[3],
                (String) row[4],
                ((Number) row[5]).longValue(),
                ((Number) row[6]).longValue(),
                (Instant) row[7],
                row[8] == null ? 0L : ((Number) row[8]).longValue()
            ))
            .toList();
    }

    @Transactional(readOnly = true)
    public String exportAnonymizedJsonl() {
        List<LedgerEvent> events = eventRepository.findAll();
        events.sort(Comparator.comparing(LedgerEvent::getSessionId).thenComparingLong(LedgerEvent::getMonotonicSeq));
        StringBuilder sb = new StringBuilder();
        for (LedgerEvent event : events) {
            LedgerEventResponse dto = toResponse(event);
            try {
                sb.append(objectMapper.writeValueAsString(dto)).append('\n');
            } catch (JsonProcessingException e) {
                throw new IllegalStateException("Failed to serialize ledger event for JSONL export", e);
            }
        }
        return sb.toString();
    }

    private long allocateNextSequence(String sessionId) {
        Optional<SessionSequence> existing = sequenceRepository.findByIdForUpdate(sessionId);
        if (existing.isPresent()) {
            SessionSequence seq = existing.get();
            long assigned = seq.getNextSeq();
            seq.setNextSeq(assigned + 1);
            sequenceRepository.save(seq);
            return assigned;
        }
        try {
            sequenceRepository.saveAndFlush(new SessionSequence(sessionId, 2L));
            return 1L;
        } catch (DataIntegrityViolationException concurrentInsert) {
            SessionSequence seq = sequenceRepository.findByIdForUpdate(sessionId)
                .orElseThrow(() -> concurrentInsert);
            long assigned = seq.getNextSeq();
            seq.setNextSeq(assigned + 1);
            sequenceRepository.save(seq);
            return assigned;
        }
    }

    private Map<String, String> redactHeaders(Map<String, String> headers) {
        if (headers == null || headers.isEmpty()) {
            return Map.of();
        }
        Map<String, String> safe = new LinkedHashMap<>();
        for (Map.Entry<String, String> entry : headers.entrySet()) {
            if (entry.getKey() == null) continue;
            String lower = entry.getKey().toLowerCase(Locale.ROOT);
            if (SENSITIVE_HEADER_KEYS.contains(lower)) {
                safe.put(entry.getKey(), "[REDACTED]");
            } else {
                safe.put(entry.getKey(), entry.getValue());
            }
        }
        return safe;
    }

    private String toJson(Object value) {
        if (value == null) return null;
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException("Invalid JSON payload field", e);
        }
    }

    private Map<String, String> parseStringMap(String json) {
        if (json == null || json.isBlank()) return Map.of();
        try {
            return objectMapper.readValue(json, new TypeReference<>() {});
        } catch (JsonProcessingException e) {
            return Map.of();
        }
    }

    private Map<String, Object> parseObjectMap(String json) {
        if (json == null || json.isBlank()) return Map.of();
        try {
            return objectMapper.readValue(json, new TypeReference<>() {});
        } catch (JsonProcessingException e) {
            return Map.of();
        }
    }

    private List<String> parseStringList(String json) {
        if (json == null || json.isBlank()) return List.of();
        try {
            return objectMapper.readValue(json, new TypeReference<>() {});
        } catch (JsonProcessingException e) {
            return List.of();
        }
    }

    private LedgerEventResponse toResponse(LedgerEvent e) {
        return new LedgerEventResponse(
            e.getId(),
            e.getEventCode(),
            e.getSessionId(),
            e.getParticipantPseudonym(),
            e.getChallengeFamily(),
            e.getChallengeVariant(),
            e.getChallengeVersion(),
            e.getScenarioSeed(),
            e.getSourceComponent(),
            e.getServerTimestamp(),
            e.getMonotonicSeq(),
            e.getSimulatedClockMs(),
            e.getToleranceWindowMs(),
            e.getMethod(),
            e.getNormalizedPath(),
            parseStringMap(e.getApprovedHeadersJson()),
            e.getPayloadLength(),
            parseObjectMap(e.getPayloadMetadataJson()),
            e.getStatusCode(),
            parseStringMap(e.getResponseHeadersJson()),
            e.getConnectionOutcome(),
            e.getInjectedCondition(),
            parseObjectMap(e.getStateBeforeJson()),
            parseObjectMap(e.getStateAfterJson()),
            e.getLogicalOperationId(),
            parseStringList(e.getResourceIdsJson()),
            e.getExpectedTransition(),
            e.isInfrastructureFailureFlag()
        );
    }
}
