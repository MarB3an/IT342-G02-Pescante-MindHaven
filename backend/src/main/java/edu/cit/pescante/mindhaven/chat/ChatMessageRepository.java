package edu.cit.pescante.mindhaven.chat;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface ChatMessageRepository extends JpaRepository<ChatMessage, UUID> {
    Page<ChatMessage> findByRoomIdOrderByCreatedAtDesc(UUID roomId, Pageable pageable);
    List<ChatMessage> findTop60ByRoomIdOrderByCreatedAtDesc(UUID roomId);
    List<ChatMessage> findTop6ByRoomIdOrderByCreatedAtDesc(UUID roomId);
    long countByRoomIdAndRemovedFalse(UUID roomId);
    long countByRemovedFalse();
}
