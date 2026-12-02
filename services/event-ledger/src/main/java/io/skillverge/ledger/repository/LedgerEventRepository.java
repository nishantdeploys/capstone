package io.skillverge.ledger.repository;

import io.skillverge.ledger.model.LedgerEvent;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface LedgerEventRepository extends JpaRepository<LedgerEvent, UUID> {

    List<LedgerEvent> findBySessionIdOrderByMonotonicSeqAsc(String sessionId);

    Optional<LedgerEvent> findBySessionIdAndEventCode(String sessionId, String eventCode);

    @Query("""
        SELECT e.sessionId, e.participantPseudonym, e.challengeFamily, e.challengeVariant,
               e.challengeVersion, e.scenarioSeed, COUNT(e), MAX(e.serverTimestamp),
               SUM(CASE WHEN e.infrastructureFailureFlag = true THEN 1 ELSE 0 END)
        FROM LedgerEvent e
        GROUP BY e.sessionId, e.participantPseudonym, e.challengeFamily, e.challengeVariant,
                 e.challengeVersion, e.scenarioSeed
        ORDER BY MAX(e.serverTimestamp) DESC
        """)
    List<Object[]> findSessionSummaries();
}
