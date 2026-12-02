package io.skillverge.gateway.client;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.util.List;
import java.util.Map;

@Component
public class ScenarioClient {

    private final RestClient restClient;

    public ScenarioClient(
        RestClient.Builder builder,
        @Value("${skillverge.scenario-engine-url:http://localhost:8082}") String baseUrl
    ) {
        this.restClient = builder.baseUrl(baseUrl).build();
    }

    public List<Map<String, Object>> fetchCatalog() {
        return restClient.get()
            .uri("/api/v1/scenarios/catalog")
            .retrieve()
            .body(new ParameterizedTypeReference<>() {});
    }

    public Map<String, Object> createScenarioSession(Map<String, Object> payload) {
        return restClient.post()
            .uri("/api/v1/scenarios/sessions")
            .contentType(MediaType.APPLICATION_JSON)
            .body(payload)
            .retrieve()
            .body(new ParameterizedTypeReference<>() {});
    }

    public Map<String, Object> execute(String sessionId, Map<String, Object> payload) {
        return restClient.post()
            .uri("/api/v1/scenarios/sessions/{sessionId}/execute", sessionId)
            .contentType(MediaType.APPLICATION_JSON)
            .body(payload)
            .retrieve()
            .body(new ParameterizedTypeReference<>() {});
    }
}
