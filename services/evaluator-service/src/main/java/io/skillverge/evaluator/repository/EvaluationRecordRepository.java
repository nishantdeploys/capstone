package io.skillverge.evaluator.repository;

import io.skillverge.evaluator.model.EvaluationRecord;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface EvaluationRecordRepository extends JpaRepository<EvaluationRecord, UUID> {
    Optional<EvaluationRecord> findTopBySessionIdOrderByEvaluatedAtDesc(String sessionId);
    List<EvaluationRecord> findTop50ByOrderByEvaluatedAtDesc();
}
