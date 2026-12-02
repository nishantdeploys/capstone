package io.skillverge.scenario;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.skillverge.scenario.dto.CreateScenarioSessionRequest;
import io.skillverge.scenario.dto.ExecuteScenarioRequest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.util.Map;

import static org.hamcrest.Matchers.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ScenarioEngineControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void catalogHasAllThreeFamiliesWithTwoVariantsEach() throws Exception {
        mockMvc.perform(get("/api/v1/scenarios/catalog"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$", hasSize(6)));
    }

    @Test
    void lostWriteVariantWithholdsFirstResponseThenHonorsIdempotencyKey() throws Exception {
        var create = new CreateScenarioSessionRequest("sc-lost-1", "p-1", "RELIABLE_AUTOMATION", "lost-write-idempotency", 42L);
        mockMvc.perform(post("/api/v1/scenarios/sessions")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(create)))
            .andExpect(status().isCreated());

        var firstPost = new ExecuteScenarioRequest("POST", "/jobs", Map.of("Idempotency-Key", "k1"), "{\"task\":\"build\"}", 100L);
        mockMvc.perform(post("/api/v1/scenarios/sessions/sc-lost-1/execute")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(firstPost)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.gatewayDirective").value("WITHHOLD_RESPONSE"))
            .andExpect(jsonPath("$.injectedCondition").value("COMMITTED_RESPONSE_LOST"))
            .andExpect(jsonPath("$.resourceIds[0]").value("J1"));

        var retrySameKey = new ExecuteScenarioRequest("POST", "/jobs", Map.of("Idempotency-Key", "k1"), "{\"task\":\"build\"}", 400L);
        mockMvc.perform(post("/api/v1/scenarios/sessions/sc-lost-1/execute")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(retrySameKey)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.statusCode").value(200))
            .andExpect(jsonPath("$.gatewayDirective").value("DELIVER"))
            .andExpect(jsonPath("$.resourceIds", hasSize(1)));
    }

    @Test
    void httpCachingVariantReturns304AndThenMutatesEtag() throws Exception {
        var create = new CreateScenarioSessionRequest("sc-cache-1", "p-2", "HTTP_CACHING", "etag-revalidation", 77L);
        mockMvc.perform(post("/api/v1/scenarios/sessions")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(create)))
            .andExpect(status().isCreated());

        String firstBody = mockMvc.perform(post("/api/v1/scenarios/sessions/sc-cache-1/execute")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new ExecuteScenarioRequest("GET", "/catalog/items", Map.of(), null, 10L))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.statusCode").value(200))
            .andReturn().getResponse().getContentAsString();

        String etag1 = objectMapper.readTree(firstBody).path("responseHeaders").path("ETag").asText();

        mockMvc.perform(post("/api/v1/scenarios/sessions/sc-cache-1/execute")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new ExecuteScenarioRequest("GET", "/catalog/items", Map.of("If-None-Match", etag1), null, 20L))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.statusCode").value(304));

        // 3rd fetch mutates ETag to v2
        mockMvc.perform(post("/api/v1/scenarios/sessions/sc-cache-1/execute")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new ExecuteScenarioRequest("GET", "/catalog/items", Map.of("If-None-Match", etag1), null, 30L))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.statusCode").value(200))
            .andExpect(jsonPath("$.injectedCondition").value("ETAG_REPRESENTATION_MUTATION"));
    }

    @Test
    void jwtValidationVariantScoresDecisions() throws Exception {
        var create = new CreateScenarioSessionRequest("sc-jwt-1", "p-3", "JWT_VALIDATION", "audience-and-expiry", 99L);
        mockMvc.perform(post("/api/v1/scenarios/sessions")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(create)))
            .andExpect(status().isCreated());

        mockMvc.perform(post("/api/v1/scenarios/sessions/sc-jwt-1/execute")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new ExecuteScenarioRequest("GET", "/auth/challenge-tokens", Map.of(), null, 10L))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.responseBody.tokens", hasSize(4)));

        String decisionsJson = "{\"decisions\":{\"tok-valid\":true,\"tok-expired\":false,\"tok-wrong-aud\":false,\"tok-tampered\":false}}";
        String res = mockMvc.perform(post("/api/v1/scenarios/sessions/sc-jwt-1/execute")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new ExecuteScenarioRequest("POST", "/auth/verify-decisions", Map.of(), decisionsJson, 20L))))
            .andExpect(status().isOk())
            .andReturn().getResponse().getContentAsString();

        JsonNode root = objectMapper.readTree(res);
        assert root.path("responseBody").path("correctCount").asInt() == 4;
    }
}
