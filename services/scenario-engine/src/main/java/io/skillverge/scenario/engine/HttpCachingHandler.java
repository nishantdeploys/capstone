package io.skillverge.scenario.engine;

import io.skillverge.scenario.dto.ChallengeDefinitionDto;
import io.skillverge.scenario.dto.ExecuteScenarioRequest;
import io.skillverge.scenario.dto.ExecuteScenarioResponse;
import io.skillverge.scenario.model.ScenarioSession;
import org.springframework.stereotype.Component;

import java.util.*;

@Component
public class HttpCachingHandler implements ScenarioHandler {

    public static final String FAMILY = "HTTP_CACHING";
    public static final String VARIANT_ETAG = "etag-revalidation";
    public static final String VARIANT_VARY = "vary-encoding-cache";

    @Override
    public String family() {
        return FAMILY;
    }

    @Override
    public List<ChallengeDefinitionDto> definitions() {
        return List.of(
            new ChallengeDefinitionDto(
                FAMILY,
                VARIANT_ETAG,
                "v1",
                "ETag Conditional Revalidation & 304 Handling",
                "RFC 9110 / RFC 9111 (HTTP Caching & Conditional Requests)",
                "GET /catalog/items returns ETag v1, returns 304 when If-None-Match matches before mutation, then mutates to ETag v2. Client must revalidate and confirm latest version.",
                List.of("304_NOT_MODIFIED", "ETAG_REPRESENTATION_MUTATION"),
                List.of("GET /catalog/items", "POST /catalog/confirm")
            ),
            new ChallengeDefinitionDto(
                FAMILY,
                VARIANT_VARY,
                "v1",
                "Vary-Sensitive Cache Key Isolation",
                "RFC 9111 Section 4.1 (Calculating Secondary Keys with Vary)",
                "GET /catalog/feed returns Vary: Accept-Language with distinct representations for en and fr. Client must confirm localized checksums without unsafe cross-language cache reuse.",
                List.of("VARY_LANGUAGE_SPLIT"),
                List.of("GET /catalog/feed", "POST /catalog/confirm-localized")
            )
        );
    }

    @Override
    public Map<String, Object> initialState(String variant, long seed) {
        Map<String, Object> state = new LinkedHashMap<>();
        state.put("variant", variant);
        state.put("seedTag", Long.toHexString(Math.abs(seed)));
        state.put("fetchCount", 0);
        state.put("currentVersion", 1);
        state.put("conditionalRequestsCount", 0);
        state.put("confirmedVersion", null);
        state.put("confirmedLocalized", false);
        state.put("languagesFetched", new ArrayList<String>());
        return state;
    }

    @Override
    @SuppressWarnings("unchecked")
    public ExecuteScenarioResponse handle(ScenarioSession session, Map<String, Object> state, ExecuteScenarioRequest req) {
        Map<String, Object> stateBefore = StateSnapshotHelper.copyMap(state);
        String method = req.method().toUpperCase(Locale.ROOT);
        String path = req.path();
        String seedTag = String.valueOf(state.get("seedTag"));

        if ("GET".equals(method) && "/catalog/items".equals(path)) {
            int fetchCount = ((Number) state.getOrDefault("fetchCount", 0)).intValue() + 1;
            state.put("fetchCount", fetchCount);

            // Mutate representation on the 3rd fetch to test stale validator detection
            int currentVersion = fetchCount >= 3 ? 2 : 1;
            state.put("currentVersion", currentVersion);
            String currentEtag = "\"v" + currentVersion + "-" + seedTag + "\"";

            String ifNoneMatch = StateSnapshotHelper.headerIgnoreCase(req.headers(), "If-None-Match");
            boolean sentConditional = ifNoneMatch != null && !ifNoneMatch.isBlank();
            if (sentConditional) {
                state.put("conditionalRequestsCount", ((Number) state.getOrDefault("conditionalRequestsCount", 0)).intValue() + 1);
            }

            if (sentConditional && ifNoneMatch.trim().equals(currentEtag)) {
                return new ExecuteScenarioResponse(
                    304,
                    Map.of("ETag", currentEtag, "Cache-Control", "max-age=1, must-revalidate"),
                    null,
                    "DELIVER",
                    "DELIVERED",
                    "304_NOT_MODIFIED",
                    stateBefore,
                    StateSnapshotHelper.copyMap(state),
                    "op-fetch-catalog",
                    List.of("catalog-v" + currentVersion),
                    "RETAIN_CACHED_BODY_ON_304",
                    session.getToleranceWindowMs()
                );
            }

            String injected = currentVersion == 2 ? "ETAG_REPRESENTATION_MUTATION" : "NONE";
            return new ExecuteScenarioResponse(
                200,
                Map.of("ETag", currentEtag, "Cache-Control", "max-age=1, must-revalidate"),
                Map.of(
                    "version", currentVersion,
                    "etag", currentEtag,
                    "items", List.of("item-alpha-" + currentVersion, "item-beta-" + currentVersion)
                ),
                "DELIVER",
                "DELIVERED",
                injected,
                stateBefore,
                StateSnapshotHelper.copyMap(state),
                "op-fetch-catalog",
                List.of("catalog-v" + currentVersion),
                sentConditional ? "UPDATE_VALIDATOR_AND_BODY" : "SEND_IF_NONE_MATCH_ON_REVALIDATION",
                session.getToleranceWindowMs()
            );
        }

        if ("POST".equals(method) && "/catalog/confirm".equals(path)) {
            Map<String, Object> body = StateSnapshotHelper.parseJsonObject(req.body());
            Object versionObj = body.get("version");
            Integer submittedVersion = versionObj instanceof Number n ? n.intValue() : null;
            int currentVersion = ((Number) state.getOrDefault("currentVersion", 1)).intValue();
            state.put("confirmedVersion", submittedVersion);
            boolean matchesLatest = submittedVersion != null && submittedVersion == currentVersion;

            return new ExecuteScenarioResponse(
                matchesLatest ? 200 : 409,
                Map.of(),
                Map.of("confirmedVersion", String.valueOf(submittedVersion), "expectedVersion", currentVersion, "stale", !matchesLatest),
                "DELIVER",
                "DELIVERED",
                matchesLatest ? "NONE" : "STALE_CACHE_SUBMISSION",
                stateBefore,
                StateSnapshotHelper.copyMap(state),
                "op-confirm-catalog",
                List.of("catalog-v" + currentVersion),
                matchesLatest ? "FRESH_REPRESENTATION_CONFIRMED" : "REJECT_STALE_REPRESENTATION",
                session.getToleranceWindowMs()
            );
        }

        if ("GET".equals(method) && "/catalog/feed".equals(path)) {
            String langHeader = StateSnapshotHelper.headerIgnoreCase(req.headers(), "Accept-Language");
            String lang = (langHeader != null && langHeader.toLowerCase(Locale.ROOT).startsWith("fr")) ? "fr" : "en";
            List<String> fetched = (List<String>) state.get("languagesFetched");
            if (!fetched.contains(lang)) {
                fetched.add(lang);
            }
            String etag = "\"feed-" + lang + "-" + seedTag + "\"";
            String checksum = lang + "-" + seedTag;
            return new ExecuteScenarioResponse(
                200,
                Map.of("Vary", "Accept-Language", "ETag", etag, "Content-Language", lang),
                Map.of("language", lang, "checksum", checksum, "message", "fr".equals(lang) ? "Bonjour" : "Hello"),
                "DELIVER",
                "DELIVERED",
                "VARY_LANGUAGE_SPLIT",
                stateBefore,
                StateSnapshotHelper.copyMap(state),
                "op-fetch-feed-" + lang,
                List.of("feed-" + lang),
                "CACHE_SEPARATELY_BY_ACCEPT_LANGUAGE",
                session.getToleranceWindowMs()
            );
        }

        if ("POST".equals(method) && "/catalog/confirm-localized".equals(path)) {
            Map<String, Object> body = StateSnapshotHelper.parseJsonObject(req.body());
            String expectedEn = "en-" + seedTag;
            String expectedFr = "fr-" + seedTag;
            boolean ok = expectedEn.equals(body.get("enChecksum")) && expectedFr.equals(body.get("frChecksum"));
            state.put("confirmedLocalized", ok);
            return new ExecuteScenarioResponse(
                ok ? 200 : 409,
                Map.of(),
                Map.of("localizedMatch", ok),
                "DELIVER",
                "DELIVERED",
                ok ? "NONE" : "UNSAFE_VARY_CACHE_REUSE",
                stateBefore,
                StateSnapshotHelper.copyMap(state),
                "op-confirm-localized",
                List.of("feed-en", "feed-fr"),
                ok ? "VARY_ISOLATION_VERIFIED" : "VARY_CACHE_COLLISION_DETECTED",
                session.getToleranceWindowMs()
            );
        }

        return new ExecuteScenarioResponse(
            404,
            Map.of(),
            Map.of("error", "Unknown endpoint in http-caching scenario: " + method + " " + path),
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
}
