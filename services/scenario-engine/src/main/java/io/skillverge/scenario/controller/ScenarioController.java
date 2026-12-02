package io.skillverge.scenario.controller;

import io.skillverge.scenario.dto.*;
import io.skillverge.scenario.service.ScenarioService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/scenarios")
public class ScenarioController {

    private final ScenarioService scenarioService;

    public ScenarioController(ScenarioService scenarioService) {
        this.scenarioService = scenarioService;
    }

    @GetMapping("/catalog")
    public List<ChallengeDefinitionDto> catalog() {
        return scenarioService.listCatalog();
    }

    @PostMapping("/sessions")
    public ResponseEntity<ScenarioSessionDto> createSession(@Valid @RequestBody CreateScenarioSessionRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(scenarioService.createSession(request));
    }

    @GetMapping("/sessions")
    public List<ScenarioSessionDto> listSessions() {
        return scenarioService.listRecentSessions();
    }

    @GetMapping("/sessions/{sessionId}")
    public ScenarioSessionDto getSession(@PathVariable String sessionId) {
        return scenarioService.getSession(sessionId);
    }

    @PostMapping("/sessions/{sessionId}/execute")
    public ExecuteScenarioResponse execute(
        @PathVariable String sessionId,
        @Valid @RequestBody ExecuteScenarioRequest request
    ) {
        return scenarioService.execute(sessionId, request);
    }
}
