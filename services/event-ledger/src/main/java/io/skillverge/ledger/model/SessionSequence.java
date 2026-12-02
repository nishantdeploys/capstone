package io.skillverge.ledger.model;

import jakarta.persistence.*;

@Entity
@Table(name = "session_sequences")
public class SessionSequence {

    @Id
    @Column(name = "session_id", nullable = false, length = 64)
    private String sessionId;

    @Column(name = "next_seq", nullable = false)
    private long nextSeq;

    public SessionSequence() {}

    public SessionSequence(String sessionId, long nextSeq) {
        this.sessionId = sessionId;
        this.nextSeq = nextSeq;
    }

    public String getSessionId() { return sessionId; }
    public void setSessionId(String sessionId) { this.sessionId = sessionId; }

    public long getNextSeq() { return nextSeq; }
    public void setNextSeq(long nextSeq) { this.nextSeq = nextSeq; }
}
