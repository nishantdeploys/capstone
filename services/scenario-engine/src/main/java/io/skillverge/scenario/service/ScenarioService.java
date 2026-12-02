package io.skillverge.scenario.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.skillverge.scenario.dto.*;
import io.skillverge.scenario.engine.ScenarioHandler;
import io.skillverge.scenario.model.ScenarioSession;
import io.skillverge.scenario.repository.ScenarioSessionRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.*;

@Service
public class ScenarioService {

    private static final long DEFAULT_TOLERANCE_MS = 250L;

    private final ScenarioSessionRepository sessionRepository;
    private final ObjectMapper objectMapper;
    private final Map<String, ScenarioHandler> handlersByFamily;

    public ScenarioService(
        ScenarioSessionRepository sessionRepository,
        ObjectMapper objectMapper,
        List<ScenarioHandler> handlers
    ) {
        this.sessionRepository = sessionRepository;
        this.objectMapper = objectMapper;
        Map<String, ScenarioHandler> map = new LinkedHashMap<>();
        for (ScenarioHandler handler : handlers) {
            map.put(handler.family(), handler);
        }
        this.handlersByFamily = Map.copyOf(map);
    }

    public List<ChallengeDefinitionDto> listCatalog() {
        return handlersByFamily.values().stream()
            .flatMap(h -> h.definitions().stream())
            .toList();
    }

    @Transactional
    public ScenarioSessionDto createSession(CreateScenarioSessionRequest req) {
        ScenarioHandler handler = handlersByFamily.get(req.challengeFamily());
        if (handler == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unknown challenge family: " + req.challengeFamily());
        }
        ChallengeDefinitionDto def = handler.definitions().stream()
            .filter(d -> d.variant().equals(req.challengeVariant()))
            .findFirst()
            .orElseThrow(() -> new ResponseStatusException(
                HttpStatus.BAD_REQUEST,
                "Unknown variant " + req.challengeVariant() + " for family " + req.challengeFamily()
            ));

        String sessionId = (req.sessionId() == null || req.sessionId().isBlank())
            ? "sess-" + UUID.randomUUID().toString().substring(0, 8)
            : req.sessionId().trim();

        if (sessionRepository.existsById(sessionId)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Session already exists: " + sessionId);
        }

        long seed = req.scenarioSeed() != null ? req.scenarioSeed() : 42L;
        Map<String, Object> initialState = handler.initialState(def.variant(), seed);

        ScenarioSession session = new ScenarioSession();
        session.setSessionId(sessionId);
        session.setParticipantPseudonym(req.participantPseudonym());
        session.setChallengeFamily(def.family());
        session.setChallengeVariant(def.variant());
        session.setChallengeVersion(def.version());
        session.setScenarioSeed(seed);
        session.setToleranceWindowMs(DEFAULT_TOLERANCE_MS);
        session.setStateJson(toJson(initialState));
        session.setCreatedAt(Instant.now());

        ScenarioSession saved = sessionRepository.save(session);
        return toDto(saved, initialState);
    }

    @Transactional(readOnly = true)
    public ScenarioSessionDto getSession(String sessionId) {
        ScenarioSession session = sessionRepository.findById(sessionId)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Scenario session not found: " + sessionId));
        return toDto(session, parseState(session.getStateJson()));
    }

    @Transactional(readOnly = true)
    public List<ScenarioSessionDto> listRecentSessions() {
        return sessionRepository.findTop50ByOrderByCreatedAtDesc().stream()
            .map(s -> toDto(s, parseState(s.getStateJson())))
            .toList();
    }

    @Transactional
    public ExecuteScenarioResponse execute(String sessionId, ExecuteScenarioRequest req) {
        ScenarioSession session = sessionRepository.findById(sessionId)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Scenario session not found: " + sessionId));

        ScenarioHandler handler = handlersByFamily.get(session.getChallengeFamily());
        if (handler == null) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Missing handler for " + session.getChallengeFamily());
        }

        Map<String, Object> state = parseState(session.getStateJson());
        ExecuteScenarioResponse response = handler.handle(session, state, req);
        session.setStateJson(toJson(state));
        sessionRepository.save(session);
        return response;
    }

    private ScenarioSessionDto toDto(ScenarioSession s, Map<String, Object> state) {
        return new ScenarioSessionDto(
            s.getSessionId(),
            s.getParticipantPseudonym(),
            s.getChallengeFamily(),
            s.getChallengeVariant(),
            s.getChallengeVersion(),
            s.getScenarioSeed(),
            s.getToleranceWindowMs(),
            state,
            s.getCreatedAt()
        );
    }

    private String toJson(Map<String, Object> map) {
        try {
            return objectMapper.writeValueAsString(map);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Failed to serialize scenario state", e);
        }
    }

    private Map<String, Object> parseState(String json) {
        try {
            return objectMapper.readValue(json, new TypeReference<>() {});
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Failed to deserialize scenario state", e);
        }
    }
}
