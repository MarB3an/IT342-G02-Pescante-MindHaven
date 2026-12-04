package edu.cit.pescante.mindhaven.triage;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "crisis_incident")
public class CrisisIncident {

    @Id
    @Column(name = "incident_id", nullable = false, updatable = false)
    private UUID incidentId;

    @Column(name = "room_id", nullable = false)
    private UUID roomId;

    @Column(name = "room_name", nullable = false, length = 100)
    private String roomName;

    @Column(name = "message_id", nullable = false, unique = true)
    private UUID messageId;

    @Column(name = "student_pseudonym_id", nullable = false)
    private UUID studentPseudonymId;

    @Column(name = "student_handle", nullable = false, length = 60)
    private String studentHandle;

    @Column(name = "message_excerpt", nullable = false, columnDefinition = "TEXT")
    private String messageExcerpt;

    @Enumerated(EnumType.STRING)
    @Column(name = "severity", nullable = false, length = 24)
    private RiskLevel severity;

    @Column(name = "risk_score", nullable = false)
    private int riskScore;

    @Column(name = "triage_source", nullable = false, length = 32)
    private String triageSource;

    @Column(name = "ai_rationale", nullable = false, columnDefinition = "TEXT")
    private String aiRationale;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 24)
    private IncidentStatus status = IncidentStatus.OPEN;

    @Column(name = "assigned_counselor_id")
    private UUID assignedCounselorId;

    @Column(name = "assigned_counselor_name", length = 120)
    private String assignedCounselorName;

    @Column(name = "resolution_notes", columnDefinition = "TEXT")
    private String resolutionNotes;

    @Column(name = "sms_dispatched", nullable = false)
    private boolean smsDispatched = false;

    @Column(name = "sms_recipient_count", nullable = false)
    private int smsRecipientCount = 0;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "acknowledged_at")
    private Instant acknowledgedAt;

    @Column(name = "resolved_at")
    private Instant resolvedAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @PrePersist
    void onCreate() {
        if (incidentId == null) {
            incidentId = UUID.randomUUID();
        }
        Instant now = Instant.now();
        if (createdAt == null) {
            createdAt = now;
        }
        updatedAt = now;
    }

    @PreUpdate
    void onUpdate() {
        updatedAt = Instant.now();
    }

    public UUID getIncidentId() {
        return incidentId;
    }

    public UUID getRoomId() {
        return roomId;
    }

    public void setRoomId(UUID roomId) {
        this.roomId = roomId;
    }

    public String getRoomName() {
        return roomName;
    }

    public void setRoomName(String roomName) {
        this.roomName = roomName;
    }

    public UUID getMessageId() {
        return messageId;
    }

    public void setMessageId(UUID messageId) {
        this.messageId = messageId;
    }

    public UUID getStudentPseudonymId() {
        return studentPseudonymId;
    }

    public void setStudentPseudonymId(UUID studentPseudonymId) {
        this.studentPseudonymId = studentPseudonymId;
    }

    public String getStudentHandle() {
        return studentHandle;
    }

    public void setStudentHandle(String studentHandle) {
        this.studentHandle = studentHandle;
    }

    public String getMessageExcerpt() {
        return messageExcerpt;
    }

    public void setMessageExcerpt(String messageExcerpt) {
        this.messageExcerpt = messageExcerpt;
    }

    public RiskLevel getSeverity() {
        return severity;
    }

    public void setSeverity(RiskLevel severity) {
        this.severity = severity;
    }

    public int getRiskScore() {
        return riskScore;
    }

    public void setRiskScore(int riskScore) {
        this.riskScore = riskScore;
    }

    public String getTriageSource() {
        return triageSource;
    }

    public void setTriageSource(String triageSource) {
        this.triageSource = triageSource;
    }

    public String getAiRationale() {
        return aiRationale;
    }

    public void setAiRationale(String aiRationale) {
        this.aiRationale = aiRationale;
    }

    public IncidentStatus getStatus() {
        return status;
    }

    public void setStatus(IncidentStatus status) {
        this.status = status;
    }

    public UUID getAssignedCounselorId() {
        return assignedCounselorId;
    }

    public void setAssignedCounselorId(UUID assignedCounselorId) {
        this.assignedCounselorId = assignedCounselorId;
    }

    public String getAssignedCounselorName() {
        return assignedCounselorName;
    }

    public void setAssignedCounselorName(String assignedCounselorName) {
        this.assignedCounselorName = assignedCounselorName;
    }

    public String getResolutionNotes() {
        return resolutionNotes;
    }

    public void setResolutionNotes(String resolutionNotes) {
        this.resolutionNotes = resolutionNotes;
    }

    public boolean isSmsDispatched() {
        return smsDispatched;
    }

    public void setSmsDispatched(boolean smsDispatched) {
        this.smsDispatched = smsDispatched;
    }

    public int getSmsRecipientCount() {
        return smsRecipientCount;
    }

    public void setSmsRecipientCount(int smsRecipientCount) {
        this.smsRecipientCount = smsRecipientCount;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getAcknowledgedAt() {
        return acknowledgedAt;
    }

    public void setAcknowledgedAt(Instant acknowledgedAt) {
        this.acknowledgedAt = acknowledgedAt;
    }

    public Instant getResolvedAt() {
        return resolvedAt;
    }

    public void setResolvedAt(Instant resolvedAt) {
        this.resolvedAt = resolvedAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
