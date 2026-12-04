package edu.cit.pescante.mindhaven.wellness;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface MoodCheckInRepository extends JpaRepository<MoodCheckIn, UUID> {
    List<MoodCheckIn> findTop20ByStudentPseudonymIdOrderByCreatedAtDesc(UUID studentPseudonymId);
}
