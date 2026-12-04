package edu.cit.pescante.mindhaven.wellness;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "mood_checkin")
public class MoodCheckIn {

    @Id
    @Column(name = "checkin_id", nullable = false, updatable = false)
    private UUID checkinId;

    @Column(name = "student_pseudonym_id", nullable = false)
    private UUID studentPseudonymId;

    @Column(name = "mood_code", nullable = false, length = 32)
    private String moodCode;

    @Column(name = "intensity", nullable = false)
    private int intensity = 3;

    @Column(name = "note", length = 240)
    private String note;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @PrePersist
    void onCreate() {
        if (checkinId == null) {
            checkinId = UUID.randomUUID();
        }
        if (createdAt == null) {
            createdAt = Instant.now();
        }
    }

    public UUID getCheckinId() {
        return checkinId;
    }

    public UUID getStudentPseudonymId() {
        return studentPseudonymId;
    }

    public void setStudentPseudonymId(UUID studentPseudonymId) {
        this.studentPseudonymId = studentPseudonymId;
    }

    public String getMoodCode() {
        return moodCode;
    }

    public void setMoodCode(String moodCode) {
        this.moodCode = moodCode;
    }

    public int getIntensity() {
        return intensity;
    }

    public void setIntensity(int intensity) {
        this.intensity = intensity;
    }

    public String getNote() {
        return note;
    }

    public void setNote(String note) {
        this.note = note;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
