package edu.cit.pescante.mindhaven.triage;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface CrisisIncidentRepository extends JpaRepository<CrisisIncident, UUID> {
    Optional<CrisisIncident> findByMessageId(UUID messageId);
    List<CrisisIncident> findAllByOrderByCreatedAtDesc();
    List<CrisisIncident> findAllByStatusOrderByCreatedAtDesc(IncidentStatus status);
    List<CrisisIncident> findAllBySeverityOrderByCreatedAtDesc(RiskLevel severity);
    List<CrisisIncident> findAllByStatusAndSeverityOrderByCreatedAtDesc(IncidentStatus status, RiskLevel severity);
    List<CrisisIncident> findAllByStudentPseudonymIdOrderByCreatedAtDesc(UUID studentPseudonymId);
    long countByStatusIn(Collection<IncidentStatus> statuses);
    long countByStatus(IncidentStatus status);
    long countBySeverityAndStatusIn(RiskLevel severity, Collection<IncidentStatus> statuses);
}
