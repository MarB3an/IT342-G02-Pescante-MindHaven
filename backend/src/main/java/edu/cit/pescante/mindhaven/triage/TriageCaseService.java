package edu.cit.pescante.mindhaven.triage;

import edu.cit.pescante.mindhaven.chat.ChatMessage;
import edu.cit.pescante.mindhaven.chat.ChatMessageRepository;
import edu.cit.pescante.mindhaven.chat.RealtimeEventHub;
import edu.cit.pescante.mindhaven.common.ApiException;
import edu.cit.pescante.mindhaven.security.AuthenticatedUser;
import edu.cit.pescante.mindhaven.user.AuditLogService;
import edu.cit.pescante.mindhaven.user.Role;
import edu.cit.pescante.mindhaven.user.StaffUser;
import edu.cit.pescante.mindhaven.user.StaffUserRepository;
import edu.cit.pescante.mindhaven.user.StudentProfile;
import edu.cit.pescante.mindhaven.user.StudentProfileRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class TriageCaseService {

    private final CrisisIncidentRepository crisisIncidentRepository;
    private final InterventionMessageRepository interventionMessageRepository;
    private final SmsAlertLogRepository smsAlertLogRepository;
    private final ChatMessageRepository chatMessageRepository;
    private final StaffUserRepository staffUserRepository;
    private final StudentProfileRepository studentProfileRepository;
    private final RealtimeEventHub eventHub;
    private final AuditLogService auditLogService;

    public TriageCaseService(
            CrisisIncidentRepository crisisIncidentRepository,
            InterventionMessageRepository interventionMessageRepository,
            SmsAlertLogRepository smsAlertLogRepository,
            ChatMessageRepository chatMessageRepository,
            StaffUserRepository staffUserRepository,
            StudentProfileRepository studentProfileRepository,
            RealtimeEventHub eventHub,
            AuditLogService auditLogService
    ) {
        this.crisisIncidentRepository = crisisIncidentRepository;
        this.interventionMessageRepository = interventionMessageRepository;
        this.smsAlertLogRepository = smsAlertLogRepository;
        this.chatMessageRepository = chatMessageRepository;
        this.staffUserRepository = staffUserRepository;
        this.studentProfileRepository = studentProfileRepository;
        this.eventHub = eventHub;
        this.auditLogService = auditLogService;
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> listIncidentsForCounselor(IncidentStatus status, RiskLevel severity) {
        List<CrisisIncident> items;
        if (status != null && severity != null) {
            items = crisisIncidentRepository.findAllByStatusAndSeverityOrderByCreatedAtDesc(status, severity);
        } else if (status != null) {
            items = crisisIncidentRepository.findAllByStatusOrderByCreatedAtDesc(status);
        } else if (severity != null) {
            items = crisisIncidentRepository.findAllBySeverityOrderByCreatedAtDesc(severity);
        } else {
            items = crisisIncidentRepository.findAllByOrderByCreatedAtDesc();
        }

        // Prioritize non-resolved ACUTE_RED incidents first, then newest
        List<CrisisIncident> sorted = items.stream()
                .sorted(Comparator
                        .comparing((CrisisIncident i) -> i.getStatus() == IncidentStatus.RESOLVED)
                        .thenComparing(i -> i.getSeverity() != RiskLevel.ACUTE_RED)
                        .thenComparing(CrisisIncident::getCreatedAt, Comparator.reverseOrder()))
                .toList();

        return sorted.stream().map(this::toIncidentSummaryView).toList();
    }

    @Transactional(readOnly = true)
    public Map<String, Object> getIncidentDetail(UUID incidentId) {
        CrisisIncident incident = crisisIncidentRepository.findById(incidentId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Crisis incident not found."));

        List<ChatMessage> contextDesc = chatMessageRepository.findTop6ByRoomIdOrderByCreatedAtDesc(incident.getRoomId());
        List<ChatMessage> contextChrono = new java.util.ArrayList<>(contextDesc);
        Collections.reverse(contextChrono);

        List<Map<String, Object>> contextMessages = contextChrono.stream().map(m -> {
            Map<String, Object> view = new LinkedHashMap<>();
            view.put("messageId", m.getMessageId());
            view.put("senderDisplayName", m.getSenderDisplayName());
            view.put("senderRole", m.getSenderRole());
            view.put("content", m.isRemoved() ? "[Removed by moderation]" : m.getContent());
            view.put("isTriggerMessage", m.getMessageId().equals(incident.getMessageId()));
            view.put("createdAt", m.getCreatedAt());
            return view;
        }).toList();

        List<Map<String, Object>> interventions = interventionMessageRepository
                .findAllByIncidentIdOrderByCreatedAtAsc(incidentId).stream()
                .map(this::toInterventionView)
                .toList();

        List<Map<String, Object>> smsAlerts = smsAlertLogRepository
                .findAllByIncidentIdOrderByCreatedAtDesc(incidentId).stream()
                .map(this::toSmsLogView)
                .toList();

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("incident", toIncidentSummaryView(incident));
        payload.put("roomContext", contextMessages);
        payload.put("interventions", interventions);
        payload.put("smsAlerts", smsAlerts);
        return payload;
    }

    @Transactional
    public Map<String, Object> acknowledgeIncident(UUID incidentId, AuthenticatedUser currentUser) {
        CrisisIncident incident = crisisIncidentRepository.findById(incidentId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Crisis incident not found."));

        if (incident.getStatus() == IncidentStatus.RESOLVED) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Cannot acknowledge an already resolved incident.");
        }

        StaffUser counselor = staffUserRepository.findById(currentUser.id())
                .filter(StaffUser::isActive)
                .orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, "Counselor account is not active."));

        incident.setStatus(IncidentStatus.ACKNOWLEDGED);
        incident.setAssignedCounselorId(counselor.getStaffId());
        incident.setAssignedCounselorName(counselor.getFullName());
        if (incident.getAcknowledgedAt() == null) {
            incident.setAcknowledgedAt(Instant.now());
        }
        incident = crisisIncidentRepository.save(incident);

        auditLogService.record(
                Role.ROLE_COUNSELOR.name(),
                counselor.getFullName(),
                "INCIDENT_ACKNOWLEDGED",
                "Acknowledged " + incident.getSeverity().name() + " incident " + incidentId + " for " + incident.getStudentHandle() + "."
        );

        Map<String, Object> summary = toIncidentSummaryView(incident);
        eventHub.broadcastCounselorTriageEvent("INCIDENT_UPDATED", summary);
        return summary;
    }

    @Transactional
    public Map<String, Object> updateIncidentStatus(
            UUID incidentId,
            AuthenticatedUser currentUser,
            UpdateIncidentStatusRequest request
    ) {
        CrisisIncident incident = crisisIncidentRepository.findById(incidentId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Crisis incident not found."));

        StaffUser counselor = staffUserRepository.findById(currentUser.id())
                .filter(StaffUser::isActive)
                .orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, "Counselor account is not active."));

        if (request.status() == IncidentStatus.RESOLVED) {
            if (request.resolutionNotes() == null || request.resolutionNotes().trim().length() < 5) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "Please provide brief clinical resolution notes (at least 5 characters) before resolving.");
            }
            incident.setResolvedAt(Instant.now());
        } else if (request.status() == IncidentStatus.ACKNOWLEDGED && incident.getAcknowledgedAt() == null) {
            incident.setAcknowledgedAt(Instant.now());
        }

        if (incident.getAssignedCounselorId() == null) {
            incident.setAssignedCounselorId(counselor.getStaffId());
            incident.setAssignedCounselorName(counselor.getFullName());
        }

        incident.setStatus(request.status());
        if (request.resolutionNotes() != null && !request.resolutionNotes().isBlank()) {
            incident.setResolutionNotes(request.resolutionNotes().trim());
        }
        incident = crisisIncidentRepository.save(incident);

        auditLogService.record(
                Role.ROLE_COUNSELOR.name(),
                counselor.getFullName(),
                "INCIDENT_STATUS_UPDATED",
                "Set incident " + incidentId + " status to " + incident.getStatus().name() + "."
        );

        Map<String, Object> summary = toIncidentSummaryView(incident);
        eventHub.broadcastCounselorTriageEvent("INCIDENT_UPDATED", summary);
        eventHub.sendToUser(incident.getStudentPseudonymId(), "CHECKIN_UPDATED", summary);
        return summary;
    }

    @Transactional
    public Map<String, Object> sendCounselorIntervention(
            UUID incidentId,
            AuthenticatedUser currentUser,
            InterventionMessageRequest request
    ) {
        CrisisIncident incident = crisisIncidentRepository.findById(incidentId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Crisis incident not found."));

        StaffUser counselor = staffUserRepository.findById(currentUser.id())
                .filter(StaffUser::isActive)
                .orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, "Counselor account is not active."));

        if (incident.getStatus() == IncidentStatus.OPEN || incident.getStatus() == IncidentStatus.ACKNOWLEDGED) {
            incident.setStatus(IncidentStatus.IN_PROGRESS);
            if (incident.getAcknowledgedAt() == null) {
                incident.setAcknowledgedAt(Instant.now());
            }
            if (incident.getAssignedCounselorId() == null) {
                incident.setAssignedCounselorId(counselor.getStaffId());
                incident.setAssignedCounselorName(counselor.getFullName());
            }
            crisisIncidentRepository.save(incident);
        }

        InterventionMessage msg = new InterventionMessage();
        msg.setIncidentId(incidentId);
        msg.setSenderId(counselor.getStaffId());
        msg.setSenderRole(Role.ROLE_COUNSELOR);
        msg.setSenderDisplayName(counselor.getFullName());
        msg.setContent(request.content().trim());
        msg = interventionMessageRepository.save(msg);

        auditLogService.record(
                Role.ROLE_COUNSELOR.name(),
                counselor.getFullName(),
                "COUNSELOR_INTERVENTION_SENT",
                "Sent private supportive check-in message for incident " + incidentId + " (" + incident.getStudentHandle() + ")."
        );

        Map<String, Object> view = toInterventionView(msg);
        eventHub.sendToUser(incident.getStudentPseudonymId(), "NEW_INTERVENTION_MESSAGE", view);
        eventHub.broadcastCounselorTriageEvent("NEW_INTERVENTION_MESSAGE", view);
        return view;
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> listStudentCheckIns(AuthenticatedUser studentUser) {
        List<CrisisIncident> incidents = crisisIncidentRepository
                .findAllByStudentPseudonymIdOrderByCreatedAtDesc(studentUser.id());

        return incidents.stream().map(incident -> {
            List<Map<String, Object>> messages = interventionMessageRepository
                    .findAllByIncidentIdOrderByCreatedAtAsc(incident.getIncidentId()).stream()
                    .map(this::toInterventionView)
                    .toList();

            Map<String, Object> thread = new LinkedHashMap<>();
            thread.put("incidentId", incident.getIncidentId());
            thread.put("roomName", incident.getRoomName());
            thread.put("severity", incident.getSeverity());
            thread.put("status", incident.getStatus());
            thread.put("assignedCounselorName", incident.getAssignedCounselorName());
            thread.put("createdAt", incident.getCreatedAt());
            thread.put("messages", messages);
            return thread;
        }).toList();
    }

    @Transactional
    public Map<String, Object> replyStudentCheckIn(
            UUID incidentId,
            AuthenticatedUser studentUser,
            InterventionMessageRequest request
    ) {
        CrisisIncident incident = crisisIncidentRepository.findById(incidentId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Support check-in thread not found."));

        if (!incident.getStudentPseudonymId().equals(studentUser.id())) {
            throw new ApiException(HttpStatus.FORBIDDEN, "You are not authorized to access another student's private check-in.");
        }

        StudentProfile profile = studentProfileRepository.findById(studentUser.id())
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Student profile not found."));

        InterventionMessage msg = new InterventionMessage();
        msg.setIncidentId(incidentId);
        msg.setSenderId(profile.getPseudonymId());
        msg.setSenderRole(Role.ROLE_STUDENT);
        msg.setSenderDisplayName(profile.getPseudonymHandle());
        msg.setContent(request.content().trim());
        msg = interventionMessageRepository.save(msg);

        Map<String, Object> view = toInterventionView(msg);
        eventHub.broadcastCounselorTriageEvent("NEW_INTERVENTION_MESSAGE", view);
        return view;
    }

    public Map<String, Object> toIncidentSummaryView(CrisisIncident incident) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("incidentId", incident.getIncidentId());
        map.put("roomId", incident.getRoomId());
        map.put("roomName", incident.getRoomName());
        map.put("messageId", incident.getMessageId());
        map.put("studentHandle", incident.getStudentHandle());
        map.put("messageExcerpt", incident.getMessageExcerpt());
        map.put("severity", incident.getSeverity());
        map.put("riskScore", incident.getRiskScore());
        map.put("triageSource", incident.getTriageSource());
        map.put("aiRationale", incident.getAiRationale());
        map.put("status", incident.getStatus());
        map.put("assignedCounselorId", incident.getAssignedCounselorId());
        map.put("assignedCounselorName", incident.getAssignedCounselorName());
        map.put("resolutionNotes", incident.getResolutionNotes());
        map.put("smsDispatched", incident.isSmsDispatched());
        map.put("smsRecipientCount", incident.getSmsRecipientCount());
        map.put("interventionCount", interventionMessageRepository.countByIncidentId(incident.getIncidentId()));
        map.put("createdAt", incident.getCreatedAt());
        map.put("acknowledgedAt", incident.getAcknowledgedAt());
        map.put("resolvedAt", incident.getResolvedAt());
        return map;
    }

    public Map<String, Object> toInterventionView(InterventionMessage m) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("interventionId", m.getInterventionId());
        map.put("incidentId", m.getIncidentId());
        map.put("senderId", m.getSenderId());
        map.put("senderRole", m.getSenderRole());
        map.put("senderDisplayName", m.getSenderDisplayName());
        map.put("content", m.getContent());
        map.put("createdAt", m.getCreatedAt());
        return map;
    }

    public Map<String, Object> toSmsLogView(SmsAlertLog log) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("alertId", log.getAlertId());
        map.put("incidentId", log.getIncidentId());
        map.put("counselorName", log.getCounselorName());
        map.put("recipientMobile", log.getRecipientMobile());
        map.put("messageBody", log.getMessageBody());
        map.put("deliveryStatus", log.getDeliveryStatus());
        map.put("providerReference", log.getProviderReference());
        map.put("createdAt", log.getCreatedAt());
        return map;
    }
}
