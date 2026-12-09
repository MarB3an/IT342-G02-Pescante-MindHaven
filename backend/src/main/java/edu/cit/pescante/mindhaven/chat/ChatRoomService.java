package edu.cit.pescante.mindhaven.chat;

import edu.cit.pescante.mindhaven.common.ApiException;
import edu.cit.pescante.mindhaven.security.AuthenticatedUser;
import edu.cit.pescante.mindhaven.triage.CrisisIncident;
import edu.cit.pescante.mindhaven.triage.CrisisIncidentRepository;
import edu.cit.pescante.mindhaven.triage.CrisisTriageService;
import edu.cit.pescante.mindhaven.triage.IncidentStatus;
import edu.cit.pescante.mindhaven.triage.RiskLevel;
import edu.cit.pescante.mindhaven.triage.SmsEscalationService;
import edu.cit.pescante.mindhaven.user.AuditLogService;
import edu.cit.pescante.mindhaven.user.OwnerType;
import edu.cit.pescante.mindhaven.user.Role;
import edu.cit.pescante.mindhaven.user.StaffUser;
import edu.cit.pescante.mindhaven.user.StaffUserRepository;
import edu.cit.pescante.mindhaven.user.StudentProfile;
import edu.cit.pescante.mindhaven.user.StudentProfileRepository;
import edu.cit.pescante.mindhaven.user.TopicRoom;
import edu.cit.pescante.mindhaven.user.TopicRoomRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
public class ChatRoomService {

    private final TopicRoomRepository topicRoomRepository;
    private final ChatMessageRepository chatMessageRepository;
    private final MessageSupportRepository messageSupportRepository;
    private final StudentProfileRepository studentProfileRepository;
    private final StaffUserRepository staffUserRepository;
    private final CrisisTriageService crisisTriageService;
    private final CrisisIncidentRepository crisisIncidentRepository;
    private final SmsEscalationService smsEscalationService;
    private final RealtimeEventHub eventHub;
    private final AuditLogService auditLogService;

    public ChatRoomService(
            TopicRoomRepository topicRoomRepository,
            ChatMessageRepository chatMessageRepository,
            MessageSupportRepository messageSupportRepository,
            StudentProfileRepository studentProfileRepository,
            StaffUserRepository staffUserRepository,
            CrisisTriageService crisisTriageService,
            CrisisIncidentRepository crisisIncidentRepository,
            SmsEscalationService smsEscalationService,
            RealtimeEventHub eventHub,
            AuditLogService auditLogService
    ) {
        this.topicRoomRepository = topicRoomRepository;
        this.chatMessageRepository = chatMessageRepository;
        this.messageSupportRepository = messageSupportRepository;
        this.studentProfileRepository = studentProfileRepository;
        this.staffUserRepository = staffUserRepository;
        this.crisisTriageService = crisisTriageService;
        this.crisisIncidentRepository = crisisIncidentRepository;
        this.smsEscalationService = smsEscalationService;
        this.eventHub = eventHub;
        this.auditLogService = auditLogService;
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> listActiveRooms() {
        return topicRoomRepository.findAllByActiveTrueOrderByRoomNameAsc().stream()
                .map(room -> {
                    Map<String, Object> view = new LinkedHashMap<>();
                    view.put("roomId", room.getRoomId());
                    view.put("roomName", room.getRoomName());
                    view.put("categorySlug", room.getCategorySlug());
                    view.put("description", room.getDescription());
                    view.put("active", room.isActive());
                    view.put("messageCount", chatMessageRepository.countByRoomIdAndRemovedFalse(room.getRoomId()));
                    return view;
                })
                .toList();
    }

    @Transactional(readOnly = true)
    public Map<String, Object> getRoomMessages(UUID roomId, AuthenticatedUser currentUser, int page, int size) {
        TopicRoom room = topicRoomRepository.findById(roomId)
                .filter(TopicRoom::isActive)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Topic room not found or archived."));

        Page<ChatMessage> messagePage = chatMessageRepository
                .findByRoomIdOrderByCreatedAtDesc(roomId, PageRequest.of(page, size));
        List<ChatMessage> chronological = new java.util.ArrayList<>(messagePage.getContent());
        Collections.reverse(chronological);

        List<UUID> msgIds = chronological.stream().map(ChatMessage::getMessageId).toList();
        Set<UUID> supportedIds = msgIds.isEmpty()
                ? Set.of()
                : messageSupportRepository.findAllByUserIdAndMessageIdIn(currentUser.id(), msgIds).stream()
                .map(MessageSupport::getMessageId)
                .collect(Collectors.toSet());

        boolean includeRiskMetadata = currentUser.role() == Role.ROLE_COUNSELOR || currentUser.role() == Role.ROLE_ADMIN;

        List<Map<String, Object>> messageViews = chronological.stream()
                .map(m -> toMessageView(m, currentUser.id(), supportedIds.contains(m.getMessageId()), includeRiskMetadata))
                .toList();

        Map<String, Object> roomView = new LinkedHashMap<>();
        roomView.put("roomId", room.getRoomId());
        roomView.put("roomName", room.getRoomName());
        roomView.put("categorySlug", room.getCategorySlug());
        roomView.put("description", room.getDescription());

        Map<String, Object> pagination = new LinkedHashMap<>();
        pagination.put("page", messagePage.getNumber());
        pagination.put("size", messagePage.getSize());
        pagination.put("totalElements", messagePage.getTotalElements());
        pagination.put("totalPages", messagePage.getTotalPages());
        pagination.put("hasNext", messagePage.hasNext());
        pagination.put("hasPrevious", messagePage.hasPrevious());

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("room", roomView);
        payload.put("messages", messageViews);
        payload.put("pagination", pagination);
        return payload;
    }

    @Transactional
    public Map<String, Object> postMessage(UUID roomId, AuthenticatedUser currentUser, SendMessageRequest request) {
        TopicRoom room = topicRoomRepository.findById(roomId)
                .filter(TopicRoom::isActive)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Topic room not found or archived."));

        String content = request.content().trim();
        if (content.isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Message cannot be empty.");
        }

        String displayName;
        String avatarCode;
        UUID senderId = currentUser.id();

        if (currentUser.ownerType() == OwnerType.STUDENT) {
            StudentProfile profile = studentProfileRepository.findById(currentUser.id())
                    .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Student profile not found."));
            displayName = profile.getPseudonymHandle();
            avatarCode = profile.getAvatarCode();
            profile.setLastSeenAt(Instant.now());
            studentProfileRepository.save(profile);
        } else {
            StaffUser staff = staffUserRepository.findById(currentUser.id())
                    .filter(StaffUser::isActive)
                    .orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, "Staff account not active."));
            displayName = staff.getFullName() + (staff.getRole() == Role.ROLE_COUNSELOR ? " (Counselor)" : " (Admin)");
            avatarCode = "counselor";
        }

        // Screen student messages in real time through the Crisis Triage Engine
        CrisisTriageService.TriageAssessment assessment = currentUser.role() == Role.ROLE_STUDENT
                ? crisisTriageService.assessMessage(content)
                : new CrisisTriageService.TriageAssessment(RiskLevel.LOW_GREEN, 0, "STAFF_MESSAGE", "Staff supportive message.");

        ChatMessage message = new ChatMessage();
        message.setRoomId(roomId);
        message.setSenderId(senderId);
        message.setSenderRole(currentUser.role());
        message.setSenderDisplayName(displayName);
        message.setSenderAvatarCode(avatarCode);
        message.setContent(content);
        message.setRiskLevel(assessment.riskLevel());
        message.setRiskScore(assessment.riskScore());
        message.setFlagged(assessment.riskLevel() != RiskLevel.LOW_GREEN);
        message = chatMessageRepository.save(message);

        Map<String, Object> safetyAlert = null;
        CrisisIncident createdIncident = null;

        if (currentUser.role() == Role.ROLE_STUDENT && assessment.riskLevel() != RiskLevel.LOW_GREEN) {
            CrisisIncident incident = new CrisisIncident();
            incident.setRoomId(room.getRoomId());
            incident.setRoomName(room.getRoomName());
            incident.setMessageId(message.getMessageId());
            incident.setStudentPseudonymId(senderId);
            incident.setStudentHandle(displayName);
            incident.setMessageExcerpt(content.length() > 400 ? content.substring(0, 400) + "..." : content);
            incident.setSeverity(assessment.riskLevel());
            incident.setRiskScore(assessment.riskScore());
            incident.setTriageSource(assessment.triageSource());
            incident.setAiRationale(assessment.rationale());
            incident.setStatus(IncidentStatus.OPEN);
            incident = crisisIncidentRepository.save(incident);

            if (assessment.riskLevel() == RiskLevel.ACUTE_RED) {
                int recipients = smsEscalationService.escalateAcuteIncident(incident);
                incident.setSmsDispatched(recipients > 0);
                incident.setSmsRecipientCount(recipients);
                incident = crisisIncidentRepository.save(incident);
            }

            createdIncident = incident;

            auditLogService.record(
                    "SYSTEM",
                    assessment.triageSource(),
                    "CRISIS_INCIDENT_CREATED",
                    "Created " + incident.getSeverity().name() + " triage incident (" + incident.getRiskScore()
                            + "/100) for " + displayName + " in room '" + room.getRoomName() + "'."
            );

            // Broadcast new incident live to all connected Counselors
            eventHub.broadcastCounselorTriageEvent("NEW_INCIDENT", toIncidentBroadcastView(incident));

            safetyAlert = buildPrivateSafetyAlert(assessment.riskLevel(), incident.getIncidentId());
        }

        // Broadcast sanitized peer message (no risk score leaked publicly to peers)
        Map<String, Object> publicMessageView = toMessageView(message, null, false, false);
        eventHub.broadcastRoomEvent(roomId, "NEW_MESSAGE", publicMessageView);

        Map<String, Object> response = new LinkedHashMap<>();
        response.put("message", toMessageView(message, currentUser.id(), false, currentUser.role() != Role.ROLE_STUDENT));
        if (safetyAlert != null) {
            response.put("safetyAlert", safetyAlert);
        }
        if (createdIncident != null) {
            response.put("incidentId", createdIncident.getIncidentId());
        }
        return response;
    }

    @Transactional
    public Map<String, Object> toggleSupport(UUID roomId, UUID messageId, AuthenticatedUser currentUser) {
        ChatMessage message = chatMessageRepository.findById(messageId)
                .filter(m -> m.getRoomId().equals(roomId) && !m.isRemoved())
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Message not found."));

        Optional<MessageSupport> existing = messageSupportRepository.findByMessageIdAndUserId(messageId, currentUser.id());
        boolean supported;
        if (existing.isPresent()) {
            messageSupportRepository.delete(existing.get());
            message.setSupportCount(Math.max(0, message.getSupportCount() - 1));
            supported = false;
        } else {
            MessageSupport support = new MessageSupport();
            support.setMessageId(messageId);
            support.setUserId(currentUser.id());
            messageSupportRepository.save(support);
            message.setSupportCount(message.getSupportCount() + 1);
            supported = true;
        }
        message = chatMessageRepository.save(message);

        Map<String, Object> updatePayload = new LinkedHashMap<>();
        updatePayload.put("messageId", message.getMessageId());
        updatePayload.put("supportCount", message.getSupportCount());
        eventHub.broadcastRoomEvent(roomId, "MESSAGE_SUPPORT_UPDATED", updatePayload);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("messageId", message.getMessageId());
        result.put("supportCount", message.getSupportCount());
        result.put("supportedByMe", supported);
        return result;
    }

    @Transactional
    public Map<String, Object> reportMessageForReview(
            UUID roomId,
            UUID messageId,
            AuthenticatedUser currentUser,
            ReportMessageRequest request
    ) {
        TopicRoom room = topicRoomRepository.findById(roomId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Topic room not found."));
        ChatMessage message = chatMessageRepository.findById(messageId)
                .filter(m -> m.getRoomId().equals(roomId) && !m.isRemoved())
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Message not found."));

        if (message.getSenderRole() != Role.ROLE_STUDENT) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Only student peer messages can be escalated to counselor triage.");
        }

        Optional<CrisisIncident> existingIncident = crisisIncidentRepository.findByMessageId(messageId);
        if (existingIncident.isPresent()) {
            return Map.of(
                    "message", "This message is already queued for campus counselor review.",
                    "incidentId", existingIncident.get().getIncidentId()
            );
        }

        String reason = request != null && request.reason() != null && !request.reason().isBlank()
                ? request.reason().trim()
                : "Flagged by a peer student for supportive counselor review.";

        message.setFlagged(true);
        if (message.getRiskLevel() == RiskLevel.LOW_GREEN) {
            message.setRiskLevel(RiskLevel.MODERATE_AMBER);
            message.setRiskScore(Math.max(message.getRiskScore(), 60));
        }
        chatMessageRepository.save(message);

        CrisisIncident incident = new CrisisIncident();
        incident.setRoomId(room.getRoomId());
        incident.setRoomName(room.getRoomName());
        incident.setMessageId(message.getMessageId());
        incident.setStudentPseudonymId(message.getSenderId());
        incident.setStudentHandle(message.getSenderDisplayName());
        incident.setMessageExcerpt(message.getContent().length() > 400
                ? message.getContent().substring(0, 400) + "..."
                : message.getContent());
        incident.setSeverity(RiskLevel.MODERATE_AMBER);
        incident.setRiskScore(message.getRiskScore());
        incident.setTriageSource("PEER_REPORT");
        incident.setAiRationale("Peer-flagged concern: " + reason);
        incident.setStatus(IncidentStatus.OPEN);
        incident = crisisIncidentRepository.save(incident);

        auditLogService.record(
                currentUser.role().name(),
                currentUser.displayName(),
                "PEER_MESSAGE_FLAGGED",
                "Flagged message " + messageId + " in room '" + room.getRoomName() + "' for counselor triage."
        );

        eventHub.broadcastCounselorTriageEvent("NEW_INCIDENT", toIncidentBroadcastView(incident));

        return Map.of(
                "message", "Thank you for looking out for your peer. A campus counselor has been notified privately.",
                "incidentId", incident.getIncidentId()
        );
    }

    @Transactional
    public Map<String, Object> removeMessage(UUID messageId, AuthenticatedUser counselor, String reason) {
        ChatMessage message = chatMessageRepository.findById(messageId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Message not found."));

        String finalReason = reason != null && !reason.isBlank()
                ? reason.trim()
                : "Removed by campus counselor to maintain a safe peer environment.";

        message.setRemoved(true);
        message.setRemovedReason(finalReason);
        chatMessageRepository.save(message);

        auditLogService.record(
                counselor.role().name(),
                counselor.displayName(),
                "MESSAGE_MODERATED",
                "Removed message " + messageId + " (reason: " + finalReason + ")."
        );

        Map<String, Object> eventPayload = new LinkedHashMap<>();
        eventPayload.put("messageId", message.getMessageId());
        eventPayload.put("removed", true);
        eventPayload.put("removedReason", finalReason);
        eventHub.broadcastRoomEvent(message.getRoomId(), "MESSAGE_REMOVED", eventPayload);

        return Map.of(
                "messageId", message.getMessageId(),
                "removed", true,
                "removedReason", finalReason
        );
    }

    public Map<String, Object> toMessageView(
            ChatMessage m,
            UUID viewerId,
            boolean supportedByMe,
            boolean includeRiskMetadata
    ) {
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("messageId", m.getMessageId());
        view.put("roomId", m.getRoomId());
        view.put("senderId", m.getSenderId());
        view.put("senderRole", m.getSenderRole());
        view.put("senderDisplayName", m.getSenderDisplayName());
        view.put("senderAvatarCode", m.getSenderAvatarCode());
        view.put("content", m.isRemoved() ? "[Message removed by counselor moderation]" : m.getContent());
        view.put("removed", m.isRemoved());
        view.put("removedReason", m.getRemovedReason());
        view.put("supportCount", m.getSupportCount());
        view.put("supportedByMe", supportedByMe);
        view.put("isOwnMessage", viewerId != null && viewerId.equals(m.getSenderId()));
        view.put("createdAt", m.getCreatedAt());
        if (includeRiskMetadata) {
            view.put("riskLevel", m.getRiskLevel());
            view.put("riskScore", m.getRiskScore());
            view.put("flagged", m.isFlagged());
        }
        return view;
    }

    private Map<String, Object> toIncidentBroadcastView(CrisisIncident incident) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("incidentId", incident.getIncidentId());
        map.put("roomId", incident.getRoomId());
        map.put("roomName", incident.getRoomName());
        map.put("studentHandle", incident.getStudentHandle());
        map.put("severity", incident.getSeverity());
        map.put("riskScore", incident.getRiskScore());
        map.put("status", incident.getStatus());
        map.put("smsDispatched", incident.isSmsDispatched());
        map.put("createdAt", incident.getCreatedAt());
        return map;
    }

    private Map<String, Object> buildPrivateSafetyAlert(RiskLevel severity, UUID incidentId) {
        Map<String, Object> alert = new LinkedHashMap<>();
        alert.put("incidentId", incidentId);
        alert.put("severity", severity);
        if (severity == RiskLevel.ACUTE_RED) {
            alert.put("title", "You are not alone — Immediate support is here.");
            alert.put("guidance", "We noticed you may be going through an acute crisis right now. An on-call campus counselor has been discreetly alerted to check in with you privately, and you can also reach a crisis responder immediately.");
        } else {
            alert.put("title", "It sounds like things feel really heavy right now.");
            alert.put("guidance", "A campus counselor has been privately notified to offer supportive check-in whenever you are ready. Try a quick Box Breathing exercise in the Calm Toolkit to ground yourself.");
        }
        alert.put("hotlines", List.of(
                Map.of("name", "NCMH Crisis Hotline (Luzon)", "number", "1553"),
                Map.of("name", "NCMH Mobile (Globe/TM)", "number", "0917-899-8727"),
                Map.of("name", "NCMH Mobile (Smart/Sun/TNT)", "number", "0908-639-2672")
        ));
        return alert;
    }
}
