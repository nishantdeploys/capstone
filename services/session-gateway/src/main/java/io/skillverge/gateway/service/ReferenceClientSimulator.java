package io.skillverge.gateway.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.skillverge.gateway.dto.GatewaySessionResponse;
import io.skillverge.gateway.dto.SimulateClientResponse;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.*;

@Service
public class ReferenceClientSimulator {

    private final GatewayService gatewayService;
    private final ObjectMapper objectMapper;

    public ReferenceClientSimulator(GatewayService gatewayService, ObjectMapper objectMapper) {
        this.gatewayService = gatewayService;
        this.objectMapper = objectMapper;
    }

    public SimulateClientResponse simulate(String sessionId, String clientProfile) {
        GatewaySessionResponse session = gatewayService.getSession(sessionId);
        List<Map<String, Object>> steps = new ArrayList<>();

        switch (session.challengeFamily()) {
            case "RELIABLE_AUTOMATION" -> simulateReliableAutomation(session, clientProfile, steps);
            case "HTTP_CACHING" -> simulateHttpCaching(session, clientProfile, steps);
            case "JWT_VALIDATION" -> simulateJwtValidation(session, clientProfile, steps);
            default -> throw new IllegalArgumentException("Unsupported family: " + session.challengeFamily());
        }

        return new SimulateClientResponse(sessionId, clientProfile, steps.size(), steps);
    }

    @SuppressWarnings("unchecked")
    private void simulateReliableAutomation(
        GatewaySessionResponse session,
        String profile,
        List<Map<String, Object>> steps
    ) {
        if ("rate-limit-retry-after".equals(session.challengeVariant())) {
            ResponseEntity<Object> r1 = gatewayService.proxyRequest(
                session.sessionId(), "POST", "/jobs",
                Map.of("Idempotency-Key", "op-rate-1"), "{\"task\":\"sync\"}", 100L
            );
            steps.add(step("POST /jobs", r1.getStatusCode().value(), r1.getBody()));

            long retryClockMs = "PREMATURE_RETRY".equals(profile) ? 350L : 1300L;
            ResponseEntity<Object> r2 = gatewayService.proxyRequest(
                session.sessionId(), "POST", "/jobs",
                Map.of("Idempotency-Key", "op-rate-1"), "{\"task\":\"sync\"}", retryClockMs
            );
            steps.add(step("POST /jobs (retry at " + retryClockMs + "ms)", r2.getStatusCode().value(), r2.getBody()));

            if (r2.getStatusCode().is2xxSuccessful() && r2.getBody() instanceof Map<?, ?> body) {
                String jobId = String.valueOf(body.get("jobId"));
                pollUntilCompletedOrBounded(session.sessionId(), jobId, profile, retryClockMs + 300L, steps);
            }
            return;
        }

        // lost-write-idempotency variant
        ResponseEntity<Object> r1 = gatewayService.proxyRequest(
            session.sessionId(), "POST", "/jobs",
            Map.of("Idempotency-Key", "key-alpha-1"), "{\"task\":\"export\"}", 100L
        );
        steps.add(step("POST /jobs (initial)", r1.getStatusCode().value(), r1.getBody()));

        String retryKey = "DUPLICATE_RETRY".equals(profile) ? "key-alpha-2" : "key-alpha-1";
        ResponseEntity<Object> r2 = gatewayService.proxyRequest(
            session.sessionId(), "POST", "/jobs",
            Map.of("Idempotency-Key", retryKey), "{\"task\":\"export\"}", 600L
        );
        steps.add(step("POST /jobs (retry key=" + retryKey + ")", r2.getStatusCode().value(), r2.getBody()));

        if (r2.getBody() instanceof Map<?, ?> body && body.get("jobId") != null) {
            String jobId = String.valueOf(body.get("jobId"));
            pollUntilCompletedOrBounded(session.sessionId(), jobId, profile, 900L, steps);
        }
    }

    private void pollUntilCompletedOrBounded(
        String sessionId,
        String jobId,
        String profile,
        long startClockMs,
        List<Map<String, Object>> steps
    ) {
        if ("OMIT_TERMINAL_POLL".equals(profile)) {
            ResponseEntity<Object> p1 = gatewayService.proxyRequest(
                sessionId, "GET", "/jobs/" + jobId, Map.of(), null, startClockMs
            );
            steps.add(step("GET /jobs/" + jobId + " (stopped early)", p1.getStatusCode().value(), p1.getBody()));
            return;
        }

        int maxPolls = "UNBOUNDED_POLLING".equals(profile) ? 7 : 4;
        for (int i = 0; i < maxPolls; i++) {
            ResponseEntity<Object> poll = gatewayService.proxyRequest(
                sessionId, "GET", "/jobs/" + jobId, Map.of(), null, startClockMs + (i * 300L)
            );
            steps.add(step("GET /jobs/" + jobId + " (poll #" + (i + 1) + ")", poll.getStatusCode().value(), poll.getBody()));
            if (!"UNBOUNDED_POLLING".equals(profile)
                && poll.getBody() instanceof Map<?, ?> map
                && "COMPLETED".equals(map.get("status"))) {
                break;
            }
        }
    }

    @SuppressWarnings("unchecked")
    private void simulateHttpCaching(
        GatewaySessionResponse session,
        String profile,
        List<Map<String, Object>> steps
    ) {
        if ("vary-encoding-cache".equals(session.challengeVariant())) {
            ResponseEntity<Object> en = gatewayService.proxyRequest(
                session.sessionId(), "GET", "/catalog/feed",
                Map.of("Accept-Language", "en"), null, 100L
            );
            steps.add(step("GET /catalog/feed (en)", en.getStatusCode().value(), en.getBody()));
            String enChecksum = en.getBody() instanceof Map<?, ?> m ? String.valueOf(m.get("checksum")) : "";

            ResponseEntity<Object> fr = gatewayService.proxyRequest(
                session.sessionId(), "GET", "/catalog/feed",
                Map.of("Accept-Language", "fr"), null, 200L
            );
            steps.add(step("GET /catalog/feed (fr)", fr.getStatusCode().value(), fr.getBody()));
            String frChecksum = fr.getBody() instanceof Map<?, ?> m ? String.valueOf(m.get("checksum")) : "";

            String submittedFr = "VARY_COLLISION".equals(profile) ? enChecksum : frChecksum;
            String payload = "{\"enChecksum\":\"" + enChecksum + "\",\"frChecksum\":\"" + submittedFr + "\"}";
            ResponseEntity<Object> confirm = gatewayService.proxyRequest(
                session.sessionId(), "POST", "/catalog/confirm-localized",
                Map.of("Content-Type", "application/json"), payload, 300L
            );
            steps.add(step("POST /catalog/confirm-localized", confirm.getStatusCode().value(), confirm.getBody()));
            return;
        }

        // etag-revalidation variant
        ResponseEntity<Object> f1 = gatewayService.proxyRequest(
            session.sessionId(), "GET", "/catalog/items", Map.of(), null, 100L
        );
        steps.add(step("GET /catalog/items (#1)", f1.getStatusCode().value(), f1.getBody()));
        String etag1 = f1.getHeaders().getFirst("ETag");

        if ("STALE_CACHE_NO_REVALIDATION".equals(profile)) {
            // Reuses v1 blindly without revalidation
            ResponseEntity<Object> confirmStale = gatewayService.proxyRequest(
                session.sessionId(), "POST", "/catalog/confirm",
                Map.of("Content-Type", "application/json"), "{\"version\":1}", 250L
            );
            steps.add(step("POST /catalog/confirm (stale v1)", confirmStale.getStatusCode().value(), confirmStale.getBody()));
            return;
        }

        Map<String, String> condHeader = etag1 != null ? Map.of("If-None-Match", etag1) : Map.of();
        ResponseEntity<Object> f2 = gatewayService.proxyRequest(
            session.sessionId(), "GET", "/catalog/items", condHeader, null, 250L
        );
        steps.add(step("GET /catalog/items (#2 conditional)", f2.getStatusCode().value(), f2.getBody()));

        ResponseEntity<Object> f3 = gatewayService.proxyRequest(
            session.sessionId(), "GET", "/catalog/items", condHeader, null, 450L
        );
        steps.add(step("GET /catalog/items (#3 after mutation)", f3.getStatusCode().value(), f3.getBody()));

        int latestVersion = f3.getBody() instanceof Map<?, ?> m && m.get("version") instanceof Number n
            ? n.intValue()
            : 1;
        ResponseEntity<Object> confirm = gatewayService.proxyRequest(
            session.sessionId(), "POST", "/catalog/confirm",
            Map.of("Content-Type", "application/json"), "{\"version\":" + latestVersion + "}", 550L
        );
        steps.add(step("POST /catalog/confirm (v" + latestVersion + ")", confirm.getStatusCode().value(), confirm.getBody()));
    }

    @SuppressWarnings("unchecked")
    private void simulateJwtValidation(
        GatewaySessionResponse session,
        String profile,
        List<Map<String, Object>> steps
    ) {
        ResponseEntity<Object> bundleResp = gatewayService.proxyRequest(
            session.sessionId(), "GET", "/auth/challenge-tokens", Map.of(), null, 100L
        );
        steps.add(step("GET /auth/challenge-tokens", bundleResp.getStatusCode().value(), bundleResp.getBody()));

        if (!(bundleResp.getBody() instanceof Map<?, ?> body)) {
            return;
        }
        String secret = String.valueOf(body.get("hmacSecret"));
        String expectedAudience = String.valueOf(body.get("expectedAudience"));
        List<Map<String, Object>> tokens = (List<Map<String, Object>>) body.get("tokens");

        Map<String, Boolean> decisions = new LinkedHashMap<>();
        for (Map<String, Object> tokenEntry : tokens) {
            String tokenId = String.valueOf(tokenEntry.get("tokenId"));
            String jwt = String.valueOf(tokenEntry.get("jwt"));
            boolean accepted = evaluateJwtByProfile(jwt, secret, expectedAudience, profile);
            decisions.put(tokenId, accepted);
        }

        try {
            String json = objectMapper.writeValueAsString(Map.of("decisions", decisions));
            ResponseEntity<Object> submit = gatewayService.proxyRequest(
                session.sessionId(), "POST", "/auth/verify-decisions",
                Map.of("Content-Type", "application/json"), json, 250L
            );
            steps.add(step("POST /auth/verify-decisions", submit.getStatusCode().value(), submit.getBody()));
        } catch (Exception e) {
            throw new IllegalStateException("Failed to serialize JWT decisions", e);
        }
    }

    @SuppressWarnings("unchecked")
    private boolean evaluateJwtByProfile(String jwt, String secret, String expectedAud, String profile) {
        try {
            String[] parts = jwt.split("\\.", -1);
            if (parts.length != 3) return false;
            String headerJson = new String(Base64.getUrlDecoder().decode(parts[0]), StandardCharsets.UTF_8);
            String payloadJson = new String(Base64.getUrlDecoder().decode(parts[1]), StandardCharsets.UTF_8);
            Map<String, Object> header = objectMapper.readValue(headerJson, Map.class);
            Map<String, Object> payload = objectMapper.readValue(payloadJson, Map.class);

            long nowSec = Instant.now().getEpochSecond();
            long exp = payload.get("exp") instanceof Number n ? n.longValue() : 0L;
            boolean notExpired = exp + 30 >= nowSec;

            if ("JWT_CLAIMS_ONLY".equals(profile)) {
                // Bug: skips signature verification and alg=none check!
                return notExpired && expectedAud.equals(payload.get("aud"));
            }

            if (!"HS256".equals(header.get("alg")) || parts[2].isBlank()) {
                return false;
            }
            String expectedSig = hmacSha256Base64Url(parts[0] + "." + parts[1], secret);
            if (!expectedSig.equals(parts[2])) {
                return false;
            }

            if ("JWT_MISSING_AUDIENCE".equals(profile)) {
                // Bug: verifies signature and expiry, omits aud check
                return notExpired;
            }

            return notExpired && expectedAud.equals(payload.get("aud"));
        } catch (Exception e) {
            return false;
        }
    }

    private String hmacSha256Base64Url(String data, String secret) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        return Base64.getUrlEncoder().withoutPadding().encodeToString(mac.doFinal(data.getBytes(StandardCharsets.UTF_8)));
    }

    private Map<String, Object> step(String action, int status, Object body) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("action", action);
        m.put("statusCode", status);
        m.put("responseBody", body);
        return m;
    }
}
