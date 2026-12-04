package edu.cit.pescante.mindhaven.triage;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface SmsAlertLogRepository extends JpaRepository<SmsAlertLog, UUID> {
    List<SmsAlertLog> findAllByIncidentIdOrderByCreatedAtDesc(UUID incidentId);
    List<SmsAlertLog> findTop30ByOrderByCreatedAtDesc();
}
