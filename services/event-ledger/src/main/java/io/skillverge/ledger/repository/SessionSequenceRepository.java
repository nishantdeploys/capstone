package io.skillverge.ledger.repository;

import io.skillverge.ledger.model.SessionSequence;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface SessionSequenceRepository extends JpaRepository<SessionSequence, String> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT s FROM SessionSequence s WHERE s.sessionId = :sessionId")
    Optional<SessionSequence> findByIdForUpdate(@Param("sessionId") String sessionId);
}
