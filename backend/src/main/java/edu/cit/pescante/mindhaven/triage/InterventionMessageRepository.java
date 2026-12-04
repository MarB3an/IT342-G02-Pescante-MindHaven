package edu.cit.pescante.mindhaven.triage;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface InterventionMessageRepository extends JpaRepository<InterventionMessage, UUID> {
    List<InterventionMessage> findAllByIncidentIdOrderByCreatedAtAsc(UUID incidentId);
    long countByIncidentId(UUID incidentId);
}
