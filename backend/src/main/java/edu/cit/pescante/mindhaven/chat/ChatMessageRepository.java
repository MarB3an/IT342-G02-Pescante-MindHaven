package edu.cit.pescante.mindhaven.chat;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface ChatMessageRepository extends JpaRepository<ChatMessage, UUID> {
    List<ChatMessage> findTop60ByRoomIdOrderByCreatedAtDesc(UUID roomId);
    List<ChatMessage> findTop6ByRoomIdOrderByCreatedAtDesc(UUID roomId);
    long countByRoomIdAndRemovedFalse(UUID roomId);
    long countByRemovedFalse();
}
