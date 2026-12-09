package edu.cit.pescante.mindhaven.wellness;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface MoodCheckInRepository extends JpaRepository<MoodCheckIn, UUID> {
    Page<MoodCheckIn> findByStudentPseudonymIdOrderByCreatedAtDesc(UUID studentPseudonymId, Pageable pageable);
}
