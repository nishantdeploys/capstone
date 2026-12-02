package io.skillverge.scenario.repository;

import io.skillverge.scenario.model.ScenarioSession;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ScenarioSessionRepository extends JpaRepository<ScenarioSession, String> {
    List<ScenarioSession> findTop50ByOrderByCreatedAtDesc();
}
