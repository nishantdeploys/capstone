package io.skillverge.evaluator;

import io.skillverge.evaluator.client.LedgerTraceClient;
import io.skillverge.evaluator.dto.TraceEventDto;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.hamcrest.Matchers.*;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class EvaluatorControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private LedgerTraceClient ledgerTraceClient;

    @Test
    void diagnosesNonIdempotentResubmissionAndLinksEvidenceEventCodes() throws Exception {
        List<TraceEventDto> trace = List.of(
            event("E1", "eval-1", "GATEWAY", "INIT", "/gw/v1/sessions/eval-1", Map.of(), 201, "SESSION_INITIALIZED", "NONE", List.of(), false),
            event("E2", "eval-1", "SCENARIO_ENGINE", "POST", "/jobs", Map.of("Idempotency-Key", "k1"), 201, "RESPONSE_WITHHELD", "COMMITTED_RESPONSE_LOST", List.of("J1"), false),
            event("E3", "eval-1", "SCENARIO_ENGINE", "POST", "/jobs", Map.of("Idempotency-Key", "k2"), 201, "DELIVERED", "NONE", List.of("J1", "J2"), false),
            event("E4", "eval-1", "SCENARIO_ENGINE", "GET", "/jobs/J2", Map.of(), 200, "DELIVERED", "TERMINAL_STATE_REACHED", List.of("J1", "J2"), false)
        );
        when(ledgerTraceClient.fetchSessionTrace("eval-1")).thenReturn(trace);

        mockMvc.perform(post("/api/v1/evaluations/sessions/eval-1/evaluate"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.deterministicScore").value(50.0))
            .andExpect(jsonPath("$.ruleBaseline.primaryLabel").value("NON_IDEMPOTENT_RESUBMISSION"))
            .andExpect(jsonPath("$.mlDiagnostic.primaryLabel").value("NON_IDEMPOTENT_RESUBMISSION"))
            .andExpect(jsonPath("$.mlDiagnostic.abstained").value(false))
            .andExpect(jsonPath("$.evidenceClaims[0].supportingEventCodes", hasItems("E2", "E3")));
    }

    @Test
    void abstainsOnInsufficientTraceEventsAndTracksReviewerAgreement() throws Exception {
        List<TraceEventDto> shortTrace = List.of(
            event("E1", "eval-short", "GATEWAY", "INIT", "/gw/v1/sessions/eval-short", Map.of(), 201, "SESSION_INITIALIZED", "NONE", List.of(), false),
            event("E2", "eval-short", "SCENARIO_ENGINE", "POST", "/jobs", Map.of("Idempotency-Key", "k1"), 201, "RESPONSE_WITHHELD", "COMMITTED_RESPONSE_LOST", List.of("J1"), false)
        );
        when(ledgerTraceClient.fetchSessionTrace("eval-short")).thenReturn(shortTrace);

        mockMvc.perform(post("/api/v1/evaluations/sessions/eval-short/evaluate"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.mlDiagnostic.abstained").value(true))
            .andExpect(jsonPath("$.mlDiagnostic.primaryLabel").value("INSUFFICIENT_EVIDENCE"));

        mockMvc.perform(post("/api/v1/evaluations/sessions/eval-short/annotations")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"reviewerId\":\"rev-1\",\"labels\":[\"INSUFFICIENT_EVIDENCE\"],\"notes\":\"Too short\"}"))
            .andExpect(status().isCreated());
        mockMvc.perform(post("/api/v1/evaluations/sessions/eval-short/annotations")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"reviewerId\":\"rev-2\",\"labels\":[\"INSUFFICIENT_EVIDENCE\"],\"notes\":\"Agreed\"}"))
            .andExpect(status().isCreated());

        mockMvc.perform(get("/api/v1/evaluations/metrics"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.annotatedSessionsWithTwoReviewers", greaterThanOrEqualTo(1)))
            .andExpect(jsonPath("$.exactReviewerAgreementRate").value(1.0));
    }

    @Test
    void invalidatesChecksOnInfrastructureFailure() throws Exception {
        List<TraceEventDto> infraTrace = List.of(
            event("E1", "eval-infra", "GATEWAY", "INIT", "/gw/v1/sessions/eval-infra", Map.of(), 201, "SESSION_INITIALIZED", "NONE", List.of(), false),
            event("E2", "eval-infra", "INFRASTRUCTURE", "POST", "/jobs", Map.of(), 503, "INFRASTRUCTURE_UNAVAILABLE", "NONE", List.of(), true)
        );
        when(ledgerTraceClient.fetchSessionTrace("eval-infra")).thenReturn(infraTrace);

        mockMvc.perform(post("/api/v1/evaluations/sessions/eval-infra/evaluate"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.infrastructureInvalidated").value(true))
            .andExpect(jsonPath("$.deterministicChecks[0].result").value("INVALIDATED_INFRA"));
    }

    private TraceEventDto event(
        String code, String sessionId, String source, String method, String path,
        Map<String, String> headers, int status, String outcome, String condition,
        List<String> resources, boolean infraFail
    ) {
        return new TraceEventDto(
            UUID.randomUUID(), code, sessionId, "p-eval",
            "RELIABLE_AUTOMATION", "lost-write-idempotency", "v1", 42L,
            source, Instant.now(), Long.parseLong(code.substring(1)), 100L, 250L,
            method, path, headers, 0, Map.of(), status, Map.of(), outcome, condition,
            Map.of(), Map.of(), "op-1", resources, "TRANSITION", infraFail
        );
    }
}
