package io.skillverge.scenario.model;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "scenario_sessions")
public class ScenarioSession {

    @Id
    @Column(name = "session_id", nullable = false, length = 64)
    private String sessionId;

    @Column(name = "participant_pseudonym", nullable = false, length = 64)
    private String participantPseudonym;

    @Column(name = "challenge_family", nullable = false, length = 64)
    private String challengeFamily;

    @Column(name = "challenge_variant", nullable = false, length = 64)
    private String challengeVariant;

    @Column(name = "challenge_version", nullable = false, length = 32)
    private String challengeVersion;

    @Column(name = "scenario_seed", nullable = false)
    private long scenarioSeed;

    @Column(name = "tolerance_window_ms", nullable = false)
    private long toleranceWindowMs;

    @Column(name = "state_json", nullable = false, columnDefinition = "text")
    private String stateJson;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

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

    public long getToleranceWindowMs() { return toleranceWindowMs; }
    public void setToleranceWindowMs(long toleranceWindowMs) { this.toleranceWindowMs = toleranceWindowMs; }

    public String getStateJson() { return stateJson; }
    public void setStateJson(String stateJson) { this.stateJson = stateJson; }

    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
}
