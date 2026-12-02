package io.skillverge.evaluator.model;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "evaluation_records", indexes = {
    @Index(name = "idx_eval_session", columnList = "session_id")
})
public class EvaluationRecord {

    @Id
    private UUID id;

    @Column(name = "session_id", nullable = false, length = 64)
    private String sessionId;

    @Column(name = "participant_pseudonym", nullable = false, length = 64)
    private String participantPseudonym;

    @Column(name = "challenge_family", nullable = false, length = 64)
    private String challengeFamily;

    @Column(name = "challenge_variant", nullable = false, length = 64)
    private String challengeVariant;

    @Column(name = "deterministic_score", nullable = false)
    private double deterministicScore;

    @Column(name = "rule_baseline_label", nullable = false, length = 128)
    private String ruleBaselineLabel;

    @Column(name = "ml_primary_label", nullable = false, length = 128)
    private String mlPrimaryLabel;

    @Column(name = "ml_confidence", nullable = false)
    private double mlConfidence;

    @Column(name = "ml_abstained", nullable = false)
    private boolean mlAbstained;

    @Column(name = "report_json", nullable = false, columnDefinition = "text")
    private String reportJson;

    @Column(name = "evaluated_at", nullable = false)
    private Instant evaluatedAt;

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }

    public String getSessionId() { return sessionId; }
    public void setSessionId(String sessionId) { this.sessionId = sessionId; }

    public String getParticipantPseudonym() { return participantPseudonym; }
    public void setParticipantPseudonym(String participantPseudonym) { this.participantPseudonym = participantPseudonym; }

    public String getChallengeFamily() { return challengeFamily; }
    public void setChallengeFamily(String challengeFamily) { this.challengeFamily = challengeFamily; }

    public String getChallengeVariant() { return challengeVariant; }
    public void setChallengeVariant(String challengeVariant) { this.challengeVariant = challengeVariant; }

    public double getDeterministicScore() { return deterministicScore; }
    public void setDeterministicScore(double deterministicScore) { this.deterministicScore = deterministicScore; }

    public String getRuleBaselineLabel() { return ruleBaselineLabel; }
    public void setRuleBaselineLabel(String ruleBaselineLabel) { this.ruleBaselineLabel = ruleBaselineLabel; }

    public String getMlPrimaryLabel() { return mlPrimaryLabel; }
    public void setMlPrimaryLabel(String mlPrimaryLabel) { this.mlPrimaryLabel = mlPrimaryLabel; }

    public double getMlConfidence() { return mlConfidence; }
    public void setMlConfidence(double mlConfidence) { this.mlConfidence = mlConfidence; }

    public boolean isMlAbstained() { return mlAbstained; }
    public void setMlAbstained(boolean mlAbstained) { this.mlAbstained = mlAbstained; }

    public String getReportJson() { return reportJson; }
    public void setReportJson(String reportJson) { this.reportJson = reportJson; }

    public Instant getEvaluatedAt() { return evaluatedAt; }
    public void setEvaluatedAt(Instant evaluatedAt) { this.evaluatedAt = evaluatedAt; }
}
