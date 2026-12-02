package io.skillverge.gateway.repository;

import io.skillverge.gateway.model.GatewaySession;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface GatewaySessionRepository extends JpaRepository<GatewaySession, String> {
    List<GatewaySession> findTop50ByOrderByStartedAtDesc();
}
