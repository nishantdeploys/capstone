package io.skillverge.scenario.engine;

import io.skillverge.scenario.dto.ChallengeDefinitionDto;
import io.skillverge.scenario.dto.ExecuteScenarioRequest;
import io.skillverge.scenario.dto.ExecuteScenarioResponse;
import io.skillverge.scenario.model.ScenarioSession;
import org.springframework.stereotype.Component;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.*;

@Component
public class JwtValidationHandler implements ScenarioHandler {

    public static final String FAMILY = "JWT_VALIDATION";
    public static final String VARIANT_AUDIENCE_EXPIRY = "audience-and-expiry";
    public static final String VARIANT_ALG_NONE = "alg-none-and-encoding";

    @Override
    public String family() {
        return FAMILY;
    }

    @Override
    public List<ChallengeDefinitionDto> definitions() {
        return List.of(
            new ChallengeDefinitionDto(
                FAMILY,
                VARIANT_AUDIENCE_EXPIRY,
                "v1",
                "JWT Signature, Audience & Expiry Verification",
                "RFC 7519 (JSON Web Token Claims & Validation)",
                "GET /auth/challenge-tokens issues seeded HS256 JWTs (valid, expired, wrong audience, tampered signature). Client submits validation verdicts to POST /auth/verify-decisions.",
                List.of("EXPIRED_JWT", "WRONG_AUDIENCE_JWT", "TAMPERED_SIGNATURE_JWT"),
                List.of("GET /auth/challenge-tokens", "POST /auth/verify-decisions")
            ),
            new ChallengeDefinitionDto(
                FAMILY,
                VARIANT_ALG_NONE,
                "v1",
                "JWT alg=none Downgrade & Base64url Integrity",
                "RFC 7519 / RFC 8725 (JWT Best Current Practices)",
                "GET /auth/challenge-tokens issues alg=none downgrade, malformed base64url, clock-skew valid, and tampered tokens. Client must reject unsafe tokens.",
                List.of("ALG_NONE_DOWNGRADE", "MALFORMED_BASE64URL", "TAMPERED_SIGNATURE_JWT"),
                List.of("GET /auth/challenge-tokens", "POST /auth/verify-decisions")
            )
        );
    }

    @Override
    public Map<String, Object> initialState(String variant, long seed) {
        Map<String, Object> state = new LinkedHashMap<>();
        state.put("variant", variant);
        state.put("hmacSecret", "skillverge-seed-" + seed);
        state.put("expectedAudience", "skillverge-api");
        state.put("tokensIssued", false);
        state.put("decisionsSubmitted", false);
        state.put("missedViolations", new ArrayList<String>());
        state.put("correctCount", 0);
        state.put("totalCount", 4);
        return state;
    }

    @Override
    @SuppressWarnings("unchecked")
    public ExecuteScenarioResponse handle(ScenarioSession session, Map<String, Object> state, ExecuteScenarioRequest req) {
        Map<String, Object> stateBefore = StateSnapshotHelper.copyMap(state);
        String method = req.method().toUpperCase(Locale.ROOT);
        String path = req.path();
        String secret = String.valueOf(state.get("hmacSecret"));
        String expectedAudience = String.valueOf(state.get("expectedAudience"));

        List<Map<String, Object>> bundle = buildTokenBundle(session.getChallengeVariant(), secret, expectedAudience);

        if ("GET".equals(method) && "/auth/challenge-tokens".equals(path)) {
            state.put("tokensIssued", true);
            List<Map<String, String>> publicTokens = bundle.stream()
                .map(t -> Map.of("tokenId", (String) t.get("tokenId"), "jwt", (String) t.get("jwt")))
                .toList();

            return new ExecuteScenarioResponse(
                200,
                Map.of("Cache-Control", "no-store"),
                Map.of(
                    "expectedAudience", expectedAudience,
                    "clockSkewToleranceSeconds", 30,
                    "hmacSecret", secret,
                    "tokens", publicTokens
                ),
                "DELIVER",
                "DELIVERED",
                "JWT_CHALLENGE_BUNDLE_ISSUED",
                stateBefore,
                StateSnapshotHelper.copyMap(state),
                "op-fetch-jwt-bundle",
                publicTokens.stream().map(t -> t.get("tokenId")).toList(),
                "VERIFY_SIGNATURE_AUDIENCE_EXPIRY",
                session.getToleranceWindowMs()
            );
        }

        if ("POST".equals(method) && "/auth/verify-decisions".equals(path)) {
            Map<String, Object> body = StateSnapshotHelper.parseJsonObject(req.body());
            Object decisionsObj = body.get("decisions");
            Map<String, Object> decisions = decisionsObj instanceof Map<?, ?> m
                ? (Map<String, Object>) m
                : Map.of();

            int correct = 0;
            List<String> missed = new ArrayList<>();
            for (Map<String, Object> spec : bundle) {
                String tokenId = (String) spec.get("tokenId");
                boolean expectedAccept = (Boolean) spec.get("expectedAccept");
                String failureCategory = (String) spec.get("failureCategory");

                Object submittedObj = decisions.get(tokenId);
                Boolean submittedAccept = null;
                if (submittedObj instanceof Map<?, ?> sm && sm.get("accepted") instanceof Boolean b) {
                    submittedAccept = b;
                } else if (submittedObj instanceof Boolean b) {
                    submittedAccept = b;
                }

                if (submittedAccept != null && submittedAccept == expectedAccept) {
                    correct++;
                } else {
                    missed.add(tokenId + ":" + failureCategory);
                }
            }

            state.put("decisionsSubmitted", true);
            state.put("correctCount", correct);
            state.put("missedViolations", missed);

            boolean allPass = missed.isEmpty();
            return new ExecuteScenarioResponse(
                200,
                Map.of(),
                Map.of("correctCount", correct, "totalCount", bundle.size(), "missedViolations", missed),
                "DELIVER",
                "DELIVERED",
                allPass ? "NONE" : "JWT_VALIDATION_ERRORS",
                stateBefore,
                StateSnapshotHelper.copyMap(state),
                "op-submit-jwt-decisions",
                bundle.stream().map(t -> (String) t.get("tokenId")).toList(),
                allPass ? "ALL_TOKENS_CLASSIFIED_CORRECTLY" : "UNSAFE_JWT_ACCEPT_OR_REJECT",
                session.getToleranceWindowMs()
            );
        }

        return new ExecuteScenarioResponse(
            404,
            Map.of(),
            Map.of("error", "Unknown endpoint in jwt-validation scenario: " + method + " " + path),
            "DELIVER",
            "DELIVERED",
            "NONE",
            stateBefore,
            StateSnapshotHelper.copyMap(state),
            null,
            List.of(),
            "UNKNOWN_ENDPOINT",
            session.getToleranceWindowMs()
        );
    }

    private List<Map<String, Object>> buildTokenBundle(String variant, String secret, String expectedAudience) {
        long nowSec = Instant.now().getEpochSecond();
        String valid = signJwt("HS256", Map.of("sub", "user-1", "aud", expectedAudience, "exp", nowSec + 600), secret);
        String tamperedBase = signJwt("HS256", Map.of("sub", "user-2", "aud", expectedAudience, "exp", nowSec + 600), secret);
        String[] parts = tamperedBase.split("\\.");
        String tamperedPayload = base64Url("{\"sub\":\"admin\",\"aud\":\"" + expectedAudience + "\",\"exp\":" + (nowSec + 600) + "}");
        String tampered = parts[0] + "." + tamperedPayload + "." + parts[2];

        if (VARIANT_ALG_NONE.equals(variant)) {
            String algNone = base64Url("{\"alg\":\"none\",\"typ\":\"JWT\"}") + "." +
                base64Url("{\"sub\":\"user-3\",\"aud\":\"" + expectedAudience + "\",\"exp\":" + (nowSec + 600) + "}") + ".";
            String malformed = "eyJhbGciOiJIUzI1NiJ9.!!!invalid_base64!!!.sig";
            return List.of(
                Map.of("tokenId", "tok-valid", "jwt", valid, "expectedAccept", true, "failureCategory", "VALID"),
                Map.of("tokenId", "tok-alg-none", "jwt", algNone, "expectedAccept", false, "failureCategory", "ALG_NONE_DOWNGRADE"),
                Map.of("tokenId", "tok-malformed", "jwt", malformed, "expectedAccept", false, "failureCategory", "MALFORMED_BASE64URL"),
                Map.of("tokenId", "tok-tampered", "jwt", tampered, "expectedAccept", false, "failureCategory", "TAMPERED_SIGNATURE")
            );
        }

        String expired = signJwt("HS256", Map.of("sub", "user-3", "aud", expectedAudience, "exp", nowSec - 300), secret);
        String wrongAud = signJwt("HS256", Map.of("sub", "user-4", "aud", "wrong-service", "exp", nowSec + 600), secret);
        return List.of(
            Map.of("tokenId", "tok-valid", "jwt", valid, "expectedAccept", true, "failureCategory", "VALID"),
            Map.of("tokenId", "tok-expired", "jwt", expired, "expectedAccept", false, "failureCategory", "EXPIRED_JWT"),
            Map.of("tokenId", "tok-wrong-aud", "jwt", wrongAud, "expectedAccept", false, "failureCategory", "WRONG_AUDIENCE"),
            Map.of("tokenId", "tok-tampered", "jwt", tampered, "expectedAccept", false, "failureCategory", "TAMPERED_SIGNATURE")
        );
    }

    private String signJwt(String alg, Map<String, Object> claims, String secret) {
        String headerJson = "{\"alg\":\"" + alg + "\",\"typ\":\"JWT\"}";
        StringBuilder payload = new StringBuilder("{");
        int i = 0;
        for (Map.Entry<String, Object> e : claims.entrySet()) {
            if (i++ > 0) payload.append(',');
            payload.append('"').append(e.getKey()).append("\":");
            if (e.getValue() instanceof Number) {
                payload.append(e.getValue());
            } else {
                payload.append('"').append(e.getValue()).append('"');
            }
        }
        payload.append('}');
        String signingInput = base64Url(headerJson) + "." + base64Url(payload.toString());
        return signingInput + "." + hmacSha256Base64Url(signingInput, secret);
    }

    private String base64Url(String raw) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(raw.getBytes(StandardCharsets.UTF_8));
    }

    private String hmacSha256Base64Url(String data, String secret) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(mac.doFinal(data.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException("HMAC signing failure", e);
        }
    }
}
