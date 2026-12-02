package io.skillverge.gateway;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.skillverge.gateway.client.LedgerClient;
import io.skillverge.gateway.client.ScenarioClient;
import io.skillverge.gateway.dto.CreateSessionRequest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.Map;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class GatewayControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockBean
    private ScenarioClient scenarioClient;

    @MockBean
    private LedgerClient ledgerClient;

    @Test
    void createsSessionWithholdsFaultyResponseAndRedactsAuthorizationHeader() throws Exception {
        when(scenarioClient.createScenarioSession(anyMap())).thenReturn(Map.of(
            "sessionId", "gw-test-1",
            "participantPseudonym", "p-demo",
            "challengeFamily", "RELIABLE_AUTOMATION",
            "challengeVariant", "lost-write-idempotency",
            "challengeVersion", "v1",
            "scenarioSeed", 42,
            "toleranceWindowMs", 250,
            "state", Map.of("jobs", Map.of())
        ));
        when(ledgerClient.appendEvent(anyMap())).thenReturn(Map.of("eventCode", "E1"));

        var req = new CreateSessionRequest("gw-test-1", "p-demo", "RELIABLE_AUTOMATION", "lost-write-idempotency", 42L);
        mockMvc.perform(post("/api/v1/gateway/sessions")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(req)))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.gatewayEndpointPrefix").value("/gw/v1/sessions/gw-test-1"));

        when(scenarioClient.execute(eq("gw-test-1"), anyMap())).thenReturn(Map.ofEntries(
            Map.entry("statusCode", 201),
            Map.entry("responseHeaders", Map.of("Location", "/jobs/J1")),
            Map.entry("responseBody", Map.of("jobId", "J1")),
            Map.entry("gatewayDirective", "WITHHOLD_RESPONSE"),
            Map.entry("connectionOutcome", "RESPONSE_WITHHELD"),
            Map.entry("injectedCondition", "COMMITTED_RESPONSE_LOST"),
            Map.entry("stateBefore", Map.of("jobsCount", 0)),
            Map.entry("stateAfter", Map.of("jobsCount", 1)),
            Map.entry("logicalOperationId", "op-create-job"),
            Map.entry("resourceIds", List.of("J1")),
            Map.entry("expectedTransition", "COMMIT_J1_WITHHOLD_RESPONSE")
        ));

        mockMvc.perform(post("/gw/v1/sessions/gw-test-1/jobs")
                .header("Idempotency-Key", "k1")
                .header("Authorization", "Bearer super-secret")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"task\":\"export\"}"))
            .andExpect(status().isGatewayTimeout())
            .andExpect(header().string("X-SkillVerge-Fault", "COMMITTED_RESPONSE_LOST"));

        verify(ledgerClient).appendEvent(argThat(event ->
            "RESPONSE_WITHHELD".equals(event.get("connectionOutcome")) &&
            "[REDACTED]".equals(((Map<?, ?>) event.get("approvedHeaders")).get("Authorization"))
        ));
    }
}
