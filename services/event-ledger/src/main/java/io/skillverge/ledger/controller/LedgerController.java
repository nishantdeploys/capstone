package io.skillverge.ledger.controller;

import io.skillverge.ledger.dto.AppendEventRequest;
import io.skillverge.ledger.dto.LedgerEventResponse;
import io.skillverge.ledger.dto.SessionSummaryResponse;
import io.skillverge.ledger.service.LedgerService;
import jakarta.validation.Valid;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/ledger")
public class LedgerController {

    private final LedgerService ledgerService;

    public LedgerController(LedgerService ledgerService) {
        this.ledgerService = ledgerService;
    }

    @PostMapping("/events")
    public ResponseEntity<LedgerEventResponse> appendEvent(@Valid @RequestBody AppendEventRequest request) {
        LedgerEventResponse saved = ledgerService.appendEvent(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(saved);
    }

    @GetMapping("/sessions")
    public List<SessionSummaryResponse> listSessions() {
        return ledgerService.listSessionSummaries();
    }

    @GetMapping("/sessions/{sessionId}/events")
    public List<LedgerEventResponse> getSessionEvents(@PathVariable String sessionId) {
        return ledgerService.getSessionEvents(sessionId);
    }

    @GetMapping("/sessions/{sessionId}/events/{eventCode}")
    public ResponseEntity<LedgerEventResponse> getSessionEvent(
        @PathVariable String sessionId,
        @PathVariable String eventCode
    ) {
        return ledgerService.getSessionEventByCode(sessionId, eventCode)
            .map(ResponseEntity::ok)
            .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @GetMapping(value = "/export/jsonl", produces = "application/x-ndjson")
    public ResponseEntity<String> exportJsonl() {
        String body = ledgerService.exportAnonymizedJsonl();
        return ResponseEntity.ok()
            .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=skillverge-traces.jsonl")
            .contentType(MediaType.parseMediaType("application/x-ndjson"))
            .body(body);
    }
}
