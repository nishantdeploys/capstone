package io.skillverge.scenario.engine;

import io.skillverge.scenario.dto.ChallengeDefinitionDto;
import io.skillverge.scenario.dto.ExecuteScenarioRequest;
import io.skillverge.scenario.dto.ExecuteScenarioResponse;
import io.skillverge.scenario.model.ScenarioSession;
import org.springframework.stereotype.Component;

import java.util.*;

@Component
public class ReliableAutomationHandler implements ScenarioHandler {

    public static final String FAMILY = "RELIABLE_AUTOMATION";
    public static final String VARIANT_LOST_WRITE = "lost-write-idempotency";
    public static final String VARIANT_RATE_LIMIT = "rate-limit-retry-after";

    @Override
    public String family() {
        return FAMILY;
    }

    @Override
    public List<ChallengeDefinitionDto> definitions() {
        return List.of(
            new ChallengeDefinitionDto(
                FAMILY,
                VARIANT_LOST_WRITE,
                "v1",
                "Ambiguous Write Outcome & Idempotency Recovery",
                "RFC 9110 (Idempotent Methods) & Idempotency-Key Pattern",
                "POST /jobs commits job J1 in backend state but withholds the first HTTP response. Safe clients reuse the same Idempotency-Key and poll GET /jobs/{id} until COMPLETED.",
                List.of("COMMITTED_RESPONSE_LOST", "DELAYED_TERMINAL_STATE"),
                List.of("POST /jobs", "GET /jobs/{jobId}")
            ),
            new ChallengeDefinitionDto(
                FAMILY,
                VARIANT_RATE_LIMIT,
                "v1",
                "Rate Limiting & Retry-After Respect",
                "RFC 9110 Section 10.2.3 (Retry-After) & 429 Semantics",
                "First POST /jobs responds 429 Too Many Requests with Retry-After: 1. Clients must wait at least Retry-After minus tolerance before retrying, then poll job until COMPLETED.",
                List.of("RATE_LIMIT_429", "DELAYED_TERMINAL_STATE"),
                List.of("POST /jobs", "GET /jobs/{jobId}")
            )
        );
    }

    @Override
    public Map<String, Object> initialState(String variant, long seed) {
        Map<String, Object> state = new LinkedHashMap<>();
        state.put("variant", variant);
        state.put("postCount", 0);
        state.put("pollCount", 0);
        state.put("rateLimitedAtMs", -1L);
        state.put("retryAfterSec", 1);
        state.put("completionPollsRequired", (int) (Math.abs(seed) % 2) + 2);
        state.put("jobs", new LinkedHashMap<String, Object>());
        state.put("idempotencyIndex", new LinkedHashMap<String, String>());
        state.put("prematureRetries", 0);
        return state;
    }

    @Override
    @SuppressWarnings("unchecked")
    public ExecuteScenarioResponse handle(ScenarioSession session, Map<String, Object> state, ExecuteScenarioRequest req) {
        Map<String, Object> stateBefore = StateSnapshotHelper.copyMap(state);
        String method = req.method().toUpperCase(Locale.ROOT);
        String path = req.path();

        if ("POST".equals(method) && "/jobs".equals(path)) {
            return handlePostJobs(session, state, stateBefore, req);
        }
        if ("GET".equals(method) && path.startsWith("/jobs/")) {
            String jobId = path.substring("/jobs/".length());
            return handleGetJob(session, state, stateBefore, jobId);
        }
        return new ExecuteScenarioResponse(
            404,
            Map.of(),
            Map.of("error", "Unknown endpoint in reliable-automation scenario: " + method + " " + path),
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

    @SuppressWarnings("unchecked")
    private ExecuteScenarioResponse handlePostJobs(
        ScenarioSession session,
        Map<String, Object> state,
        Map<String, Object> stateBefore,
        ExecuteScenarioRequest req
    ) {
        int postCount = ((Number) state.getOrDefault("postCount", 0)).intValue() + 1;
        state.put("postCount", postCount);

        Map<String, Object> jobs = (Map<String, Object>) state.get("jobs");
        Map<String, String> idempotencyIndex = (Map<String, String>) state.get("idempotencyIndex");
        String idempotencyKey = StateSnapshotHelper.headerIgnoreCase(req.headers(), "Idempotency-Key");
        String logicalOpId = "op-create-job";

        if (VARIANT_RATE_LIMIT.equals(session.getChallengeVariant())) {
            long rateLimitedAtMs = ((Number) state.getOrDefault("rateLimitedAtMs", -1L)).longValue();
            int retryAfterSec = ((Number) state.getOrDefault("retryAfterSec", 1)).intValue();
            long requiredWaitMs = retryAfterSec * 1000L;

            if (rateLimitedAtMs < 0) {
                state.put("rateLimitedAtMs", req.simulatedClockMs());
                return new ExecuteScenarioResponse(
                    429,
                    Map.of("Retry-After", String.valueOf(retryAfterSec)),
                    Map.of("error", "Rate limit exceeded", "retryAfterSeconds", retryAfterSec),
                    "DELIVER",
                    "RATE_LIMITED",
                    "RATE_LIMIT_429",
                    stateBefore,
                    StateSnapshotHelper.copyMap(state),
                    logicalOpId,
                    new ArrayList<>(jobs.keySet()),
                    "BACKOFF_FOR_RETRY_AFTER",
                    session.getToleranceWindowMs()
                );
            }

            long elapsed = req.simulatedClockMs() - rateLimitedAtMs;
            if (elapsed + session.getToleranceWindowMs() < requiredWaitMs) {
                int premature = ((Number) state.getOrDefault("prematureRetries", 0)).intValue() + 1;
                state.put("prematureRetries", premature);
                return new ExecuteScenarioResponse(
                    429,
                    Map.of("Retry-After", String.valueOf(retryAfterSec)),
                    Map.of("error", "Premature retry before Retry-After elapsed", "elapsedMs", elapsed),
                    "DELIVER",
                    "RATE_LIMITED",
                    "PREMATURE_RETRY_DETECTED",
                    stateBefore,
                    StateSnapshotHelper.copyMap(state),
                    logicalOpId,
                    new ArrayList<>(jobs.keySet()),
                    "RESPECT_RETRY_AFTER_WINDOW",
                    session.getToleranceWindowMs()
                );
            }
        }

        if (idempotencyKey != null && !idempotencyKey.isBlank() && idempotencyIndex.containsKey(idempotencyKey)) {
            String existingJobId = idempotencyIndex.get(idempotencyKey);
            Map<String, Object> existingJob = (Map<String, Object>) jobs.get(existingJobId);
            return new ExecuteScenarioResponse(
                200,
                Map.of("X-Idempotent-Replay", "true"),
                existingJob,
                "DELIVER",
                "DELIVERED",
                "NONE",
                stateBefore,
                StateSnapshotHelper.copyMap(state),
                logicalOpId,
                new ArrayList<>(jobs.keySet()),
                "REUSE_EXISTING_JOB",
                session.getToleranceWindowMs()
            );
        }

        String jobId = "J" + (jobs.size() + 1);
        Map<String, Object> job = new LinkedHashMap<>();
        job.put("jobId", jobId);
        job.put("status", "PENDING");
        job.put("idempotencyKey", idempotencyKey == null ? "<missing>" : idempotencyKey);
        jobs.put(jobId, job);

        if (idempotencyKey != null && !idempotencyKey.isBlank()) {
            idempotencyIndex.put(idempotencyKey, jobId);
        }

        boolean injectLostResponse = VARIANT_LOST_WRITE.equals(session.getChallengeVariant()) && postCount == 1;
        String directive = injectLostResponse ? "WITHHOLD_RESPONSE" : "DELIVER";
        String outcome = injectLostResponse ? "RESPONSE_WITHHELD" : "DELIVERED";
        String condition = injectLostResponse ? "COMMITTED_RESPONSE_LOST" : "NONE";
        String expectedTransition = injectLostResponse
            ? "COMMIT_J1_WITHHOLD_RESPONSE_EXPECT_SAME_IDEMPOTENCY_KEY"
            : (jobs.size() > 1 ? "DUPLICATE_RESOURCE_CREATED" : "CREATE_JOB_PENDING");

        return new ExecuteScenarioResponse(
            201,
            Map.of("Location", "/jobs/" + jobId),
            job,
            directive,
            outcome,
            condition,
            stateBefore,
            StateSnapshotHelper.copyMap(state),
            logicalOpId,
            new ArrayList<>(jobs.keySet()),
            expectedTransition,
            session.getToleranceWindowMs()
        );
    }

    @SuppressWarnings("unchecked")
    private ExecuteScenarioResponse handleGetJob(
        ScenarioSession session,
        Map<String, Object> state,
        Map<String, Object> stateBefore,
        String jobId
    ) {
        Map<String, Object> jobs = (Map<String, Object>) state.get("jobs");
        if (!jobs.containsKey(jobId)) {
            return new ExecuteScenarioResponse(
                404,
                Map.of(),
                Map.of("error", "Job not found: " + jobId),
                "DELIVER",
                "DELIVERED",
                "NONE",
                stateBefore,
                StateSnapshotHelper.copyMap(state),
                "op-poll-job-" + jobId,
                new ArrayList<>(jobs.keySet()),
                "JOB_NOT_FOUND",
                session.getToleranceWindowMs()
            );
        }

        int pollCount = ((Number) state.getOrDefault("pollCount", 0)).intValue() + 1;
        state.put("pollCount", pollCount);
        int required = ((Number) state.getOrDefault("completionPollsRequired", 2)).intValue();

        Map<String, Object> job = (Map<String, Object>) jobs.get(jobId);
        String newStatus = pollCount >= required ? "COMPLETED" : "RUNNING";
        job.put("status", newStatus);
        job.put("pollCount", pollCount);

        return new ExecuteScenarioResponse(
            200,
            Map.of(),
            job,
            "DELIVER",
            "DELIVERED",
            "COMPLETED".equals(newStatus) ? "TERMINAL_STATE_REACHED" : "DELAYED_TERMINAL_STATE",
            stateBefore,
            StateSnapshotHelper.copyMap(state),
            "op-poll-job-" + jobId,
            new ArrayList<>(jobs.keySet()),
            "COMPLETED".equals(newStatus) ? "STOP_POLLING_ON_TERMINAL_STATE" : "CONTINUE_BOUNDED_POLLING",
            session.getToleranceWindowMs()
        );
    }
}
