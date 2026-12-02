package io.skillverge.evaluator.repository;

import io.skillverge.evaluator.model.ReviewerAnnotation;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface ReviewerAnnotationRepository extends JpaRepository<ReviewerAnnotation, UUID> {
    List<ReviewerAnnotation> findBySessionIdOrderByCreatedAtAsc(String sessionId);
}
