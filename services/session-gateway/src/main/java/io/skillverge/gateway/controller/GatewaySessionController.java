package io.skillverge.gateway.controller;

import io.skillverge.gateway.client.ScenarioClient;
import io.skillverge.gateway.dto.*;
import io.skillverge.gateway.service.GatewayService;
import io.skillverge.gateway.service.ReferenceClientSimulator;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/gateway")
public class GatewaySessionController {

    private final GatewayService gatewayService;
    private final ScenarioClient scenarioClient;
    private final ReferenceClientSimulator simulator;

    public GatewaySessionController(
        GatewayService gatewayService,
        ScenarioClient scenarioClient,
        ReferenceClientSimulator simulator
    ) {
        this.gatewayService = gatewayService;
        this.scenarioClient = scenarioClient;
        this.simulator = simulator;
    }

    @GetMapping("/catalog")
    public List<Map<String, Object>> catalog() {
        return scenarioClient.fetchCatalog();
    }

    @PostMapping("/sessions")
    public ResponseEntity<GatewaySessionResponse> createSession(@Valid @RequestBody CreateSessionRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(gatewayService.createSession(request));
    }

    @GetMapping("/sessions")
    public List<GatewaySessionResponse> listSessions() {
        return gatewayService.listSessions();
    }

    @GetMapping("/sessions/{sessionId}")
    public GatewaySessionResponse getSession(@PathVariable String sessionId) {
        return gatewayService.getSession(sessionId);
    }

    @PostMapping("/sessions/{sessionId}/simulate-client")
    public SimulateClientResponse simulateClient(
        @PathVariable String sessionId,
        @Valid @RequestBody SimulateClientRequest request
    ) {
        return simulator.simulate(sessionId, request.clientProfile());
    }
}
