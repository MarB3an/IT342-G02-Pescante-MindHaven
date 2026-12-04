package edu.cit.pescante.mindhaven.chat;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface MessageSupportRepository extends JpaRepository<MessageSupport, UUID> {
    Optional<MessageSupport> findByMessageIdAndUserId(UUID messageId, UUID userId);
    List<MessageSupport> findAllByUserIdAndMessageIdIn(UUID userId, List<UUID> messageIds);
}
