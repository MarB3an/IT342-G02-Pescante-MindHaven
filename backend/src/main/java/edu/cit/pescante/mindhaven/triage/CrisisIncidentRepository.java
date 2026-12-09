package edu.cit.pescante.mindhaven.triage;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface CrisisIncidentRepository extends JpaRepository<CrisisIncident, UUID> {
    Optional<CrisisIncident> findByMessageId(UUID messageId);

    @Query("""
            SELECT i FROM CrisisIncident i
            WHERE (:status IS NULL OR i.status = :status)
              AND (:severity IS NULL OR i.severity = :severity)
            ORDER BY
              CASE WHEN i.status = edu.cit.pescante.mindhaven.triage.IncidentStatus.RESOLVED THEN 1 ELSE 0 END ASC,
              CASE WHEN i.severity = edu.cit.pescante.mindhaven.triage.RiskLevel.ACUTE_RED THEN 0 ELSE 1 END ASC,
              i.createdAt DESC
            """)
    Page<CrisisIncident> findFilteredPrioritized(
            @Param("status") IncidentStatus status,
            @Param("severity") RiskLevel severity,
            Pageable pageable
    );

    List<CrisisIncident> findAllByStudentPseudonymIdOrderByCreatedAtDesc(UUID studentPseudonymId);
    long countByStatusIn(Collection<IncidentStatus> statuses);
    long countByStatus(IncidentStatus status);
    long countBySeverityAndStatusIn(RiskLevel severity, Collection<IncidentStatus> statuses);
}
