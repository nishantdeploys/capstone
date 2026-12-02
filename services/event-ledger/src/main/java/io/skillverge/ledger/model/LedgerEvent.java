package io.skillverge.ledger.model;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(
    name = "ledger_events",
    uniqueConstraints = {
        @UniqueConstraint(name = "uk_session_monotonic_seq", columnNames = {"session_id", "monotonic_seq"})
    },
    indexes = {
        @Index(name = "idx_ledger_session_seq", columnList = "session_id, monotonic_seq"),
        @Index(name = "idx_ledger_pseudonym", columnList = "participant_pseudonym")
    }
)
public class LedgerEvent {

    @Id
    @Column(nullable = false, updatable = false)
    private UUID id;

    @Column(name = "event_code", nullable = false, updatable = false, length = 32)
    private String eventCode;

    @Column(name = "session_id", nullable = false, updatable = false, length = 64)
    private String sessionId;

    @Column(name = "participant_pseudonym", nullable = false, updatable = false, length = 64)
    private String participantPseudonym;

    @Column(name = "challenge_family", nullable = false, updatable = false, length = 64)
    private String challengeFamily;

    @Column(name = "challenge_variant", nullable = false, updatable = false, length = 64)
    private String challengeVariant;

    @Column(name = "challenge_version", nullable = false, updatable = false, length = 32)
    private String challengeVersion;

    @Column(name = "scenario_seed", nullable = false, updatable = false)
    private long scenarioSeed;

    @Column(name = "source_component", nullable = false, updatable = false, length = 32)
    private String sourceComponent;

    @Column(name = "server_timestamp", nullable = false, updatable = false)
    private Instant serverTimestamp;

    @Column(name = "monotonic_seq", nullable = false, updatable = false)
    private long monotonicSeq;

    @Column(name = "simulated_clock_ms", nullable = false, updatable = false)
    private long simulatedClockMs;

    @Column(name = "tolerance_window_ms", nullable = false, updatable = false)
    private long toleranceWindowMs;

    @Column(name = "method", updatable = false, length = 16)
    private String method;

    @Column(name = "normalized_path", updatable = false, length = 256)
    private String normalizedPath;

    @Column(name = "approved_headers_json", updatable = false, columnDefinition = "text")
    private String approvedHeadersJson;

    @Column(name = "payload_length", updatable = false)
    private Integer payloadLength;

    @Column(name = "payload_metadata_json", updatable = false, columnDefinition = "text")
    private String payloadMetadataJson;

    @Column(name = "status_code", updatable = false)
    private Integer statusCode;

    @Column(name = "response_headers_json", updatable = false, columnDefinition = "text")
    private String responseHeadersJson;

    @Column(name = "connection_outcome", nullable = false, updatable = false, length = 64)
    private String connectionOutcome;

    @Column(name = "injected_condition", nullable = false, updatable = false, length = 64)
    private String injectedCondition;

    @Column(name = "state_before_json", updatable = false, columnDefinition = "text")
    private String stateBeforeJson;

    @Column(name = "state_after_json", updatable = false, columnDefinition = "text")
    private String stateAfterJson;

    @Column(name = "logical_operation_id", updatable = false, length = 128)
    private String logicalOperationId;

    @Column(name = "resource_ids_json", updatable = false, columnDefinition = "text")
    private String resourceIdsJson;

    @Column(name = "expected_transition", updatable = false, length = 256)
    private String expectedTransition;

    @Column(name = "infrastructure_failure_flag", nullable = false, updatable = false)
    private boolean infrastructureFailureFlag;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }

    public String getEventCode() { return eventCode; }
    public void setEventCode(String eventCode) { this.eventCode = eventCode; }

    public String getSessionId() { return sessionId; }
    public void setSessionId(String sessionId) { this.sessionId = sessionId; }

    public String getParticipantPseudonym() { return participantPseudonym; }
    public void setParticipantPseudonym(String participantPseudonym) { this.participantPseudonym = participantPseudonym; }

    public String getChallengeFamily() { return challengeFamily; }
    public void setChallengeFamily(String challengeFamily) { this.challengeFamily = challengeFamily; }

    public String getChallengeVariant() { return challengeVariant; }
    public void setChallengeVariant(String challengeVariant) { this.challengeVariant = challengeVariant; }

    public String getChallengeVersion() { return challengeVersion; }
    public void setChallengeVersion(String challengeVersion) { this.challengeVersion = challengeVersion; }

    public long getScenarioSeed() { return scenarioSeed; }
    public void setScenarioSeed(long scenarioSeed) { this.scenarioSeed = scenarioSeed; }

    public String getSourceComponent() { return sourceComponent; }
    public void setSourceComponent(String sourceComponent) { this.sourceComponent = sourceComponent; }

    public Instant getServerTimestamp() { return serverTimestamp; }
    public void setServerTimestamp(Instant serverTimestamp) { this.serverTimestamp = serverTimestamp; }

    public long getMonotonicSeq() { return monotonicSeq; }
    public void setMonotonicSeq(long monotonicSeq) { this.monotonicSeq = monotonicSeq; }

    public long getSimulatedClockMs() { return simulatedClockMs; }
    public void setSimulatedClockMs(long simulatedClockMs) { this.simulatedClockMs = simulatedClockMs; }

    public long getToleranceWindowMs() { return toleranceWindowMs; }
    public void setToleranceWindowMs(long toleranceWindowMs) { this.toleranceWindowMs = toleranceWindowMs; }

    public String getMethod() { return method; }
    public void setMethod(String method) { this.method = method; }

    public String getNormalizedPath() { return normalizedPath; }
    public void setNormalizedPath(String normalizedPath) { this.normalizedPath = normalizedPath; }

    public String getApprovedHeadersJson() { return approvedHeadersJson; }
    public void setApprovedHeadersJson(String approvedHeadersJson) { this.approvedHeadersJson = approvedHeadersJson; }

    public Integer getPayloadLength() { return payloadLength; }
    public void setPayloadLength(Integer payloadLength) { this.payloadLength = payloadLength; }

    public String getPayloadMetadataJson() { return payloadMetadataJson; }
    public void setPayloadMetadataJson(String payloadMetadataJson) { this.payloadMetadataJson = payloadMetadataJson; }

    public Integer getStatusCode() { return statusCode; }
    public void setStatusCode(Integer statusCode) { this.statusCode = statusCode; }

    public String getResponseHeadersJson() { return responseHeadersJson; }
    public void setResponseHeadersJson(String responseHeadersJson) { this.responseHeadersJson = responseHeadersJson; }

    public String getConnectionOutcome() { return connectionOutcome; }
    public void setConnectionOutcome(String connectionOutcome) { this.connectionOutcome = connectionOutcome; }

    public String getInjectedCondition() { return injectedCondition; }
    public void setInjectedCondition(String injectedCondition) { this.injectedCondition = injectedCondition; }

    public String getStateBeforeJson() { return stateBeforeJson; }
    public void setStateBeforeJson(String stateBeforeJson) { this.stateBeforeJson = stateBeforeJson; }

    public String getStateAfterJson() { return stateAfterJson; }
    public void setStateAfterJson(String stateAfterJson) { this.stateAfterJson = stateAfterJson; }

    public String getLogicalOperationId() { return logicalOperationId; }
    public void setLogicalOperationId(String logicalOperationId) { this.logicalOperationId = logicalOperationId; }

    public String getResourceIdsJson() { return resourceIdsJson; }
    public void setResourceIdsJson(String resourceIdsJson) { this.resourceIdsJson = resourceIdsJson; }

    public String getExpectedTransition() { return expectedTransition; }
    public void setExpectedTransition(String expectedTransition) { this.expectedTransition = expectedTransition; }

    public boolean isInfrastructureFailureFlag() { return infrastructureFailureFlag; }
    public void setInfrastructureFailureFlag(boolean infrastructureFailureFlag) { this.infrastructureFailureFlag = infrastructureFailureFlag; }

    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
}
