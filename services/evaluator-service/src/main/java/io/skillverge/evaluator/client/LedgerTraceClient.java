package io.skillverge.evaluator.client;

import io.skillverge.evaluator.dto.TraceEventDto;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.util.List;

@Component
public class LedgerTraceClient {

    private final RestClient restClient;

    public LedgerTraceClient(
        RestClient.Builder builder,
        @Value("${skillverge.event-ledger-url:http://localhost:8083}") String baseUrl
    ) {
        this.restClient = builder.baseUrl(baseUrl).build();
    }

    public List<TraceEventDto> fetchSessionTrace(String sessionId) {
        List<TraceEventDto> events = restClient.get()
            .uri("/api/v1/ledger/sessions/{sessionId}/events", sessionId)
            .retrieve()
            .body(new ParameterizedTypeReference<>() {});
        return events != null ? events : List.of();
    }
}
