package io.skillverge.gateway.client;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.util.Map;

@Component
public class LedgerClient {

    private final RestClient restClient;

    public LedgerClient(
        RestClient.Builder builder,
        @Value("${skillverge.event-ledger-url:http://localhost:8083}") String baseUrl
    ) {
        this.restClient = builder.baseUrl(baseUrl).build();
    }

    public Map<String, Object> appendEvent(Map<String, Object> eventPayload) {
        return restClient.post()
            .uri("/api/v1/ledger/events")
            .contentType(MediaType.APPLICATION_JSON)
            .body(eventPayload)
            .retrieve()
            .body(new ParameterizedTypeReference<>() {});
    }
}
