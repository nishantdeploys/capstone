package io.skillverge.ledger;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.skillverge.ledger.dto.AppendEventRequest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.Map;

import static org.hamcrest.Matchers.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class LedgerControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void appendsOrderedImmutableEventsAndRedactsSensitiveHeaders() throws Exception {
        AppendEventRequest first = new AppendEventRequest(
            "sess-100",
            "participant-a7f2",
            "RELIABLE_AUTOMATION",
            "lost-write-idempotency",
            "v1",
            42L,
            "SCENARIO_ENGINE",
            100L,
            250L,
            "POST",
            "/jobs",
            Map.of("Idempotency-Key", "k1", "Authorization", "Bearer secret-token"),
            36,
            Map.of("taskType", "export"),
            201,
            Map.of("X-Request-Id", "req-1"),
            "RESPONSE_WITHHELD",
            "COMMITTED_RESPONSE_LOST",
            Map.of("jobsCount", 0),
            Map.of("jobsCount", 1),
            "op-1",
            List.of("J1"),
            "CREATE_JOB_OR_RETURN_EXISTING",
            false
        );

        mockMvc.perform(post("/api/v1/ledger/events")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(first)))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.eventCode").value("E1"))
            .andExpect(jsonPath("$.monotonicSeq").value(1))
            .andExpect(jsonPath("$.approvedHeaders.Authorization").value("[REDACTED]"))
            .andExpect(jsonPath("$.approvedHeaders['Idempotency-Key']").value("k1"));

        AppendEventRequest second = new AppendEventRequest(
            "sess-100",
            "participant-a7f2",
            "RELIABLE_AUTOMATION",
            "lost-write-idempotency",
            "v1",
            42L,
            "GATEWAY",
            450L,
            250L,
            "POST",
            "/jobs",
            Map.of("Idempotency-Key", "k2"),
            36,
            Map.of("taskType", "export"),
            201,
            Map.of(),
            "DELIVERED",
            "NONE",
            Map.of("jobsCount", 1),
            Map.of("jobsCount", 2),
            "op-1",
            List.of("J1", "J2"),
            "REUSE_EXISTING_JOB",
            false
        );

        mockMvc.perform(post("/api/v1/ledger/events")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(second)))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.eventCode").value("E2"))
            .andExpect(jsonPath("$.monotonicSeq").value(2));

        mockMvc.perform(get("/api/v1/ledger/sessions/sess-100/events"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$", hasSize(2)))
            .andExpect(jsonPath("$[0].eventCode").value("E1"))
            .andExpect(jsonPath("$[1].eventCode").value("E2"));

        mockMvc.perform(get("/api/v1/ledger/export/jsonl"))
            .andExpect(status().isOk())
            .andExpect(content().string(containsString("\"eventCode\":\"E1\"")))
            .andExpect(content().string(not(containsString("secret-token"))));
    }
}
