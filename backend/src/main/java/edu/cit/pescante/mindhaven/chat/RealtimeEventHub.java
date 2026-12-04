package edu.cit.pescante.mindhaven.chat;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;

import java.io.IOException;
import java.time.Instant;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArraySet;

@Component
public class RealtimeEventHub {

    private static final Logger log = LoggerFactory.getLogger(RealtimeEventHub.class);

    private final Map<UUID, Set<WebSocketSession>> roomSessions = new ConcurrentHashMap<>();
    private final Set<WebSocketSession> counselorTriageSessions = new CopyOnWriteArraySet<>();
    private final Map<UUID, Set<WebSocketSession>> userSessions = new ConcurrentHashMap<>();

    public void registerRoomSession(UUID roomId, WebSocketSession session) {
        roomSessions.computeIfAbsent(roomId, k -> new CopyOnWriteArraySet<>()).add(session);
    }

    public void registerCounselorTriageSession(WebSocketSession session) {
        counselorTriageSessions.add(session);
    }

    public void registerUserSession(UUID userId, WebSocketSession session) {
        userSessions.computeIfAbsent(userId, k -> new CopyOnWriteArraySet<>()).add(session);
    }

    public void unregister(WebSocketSession session) {
        counselorTriageSessions.remove(session);
        roomSessions.values().forEach(set -> set.remove(session));
        userSessions.values().forEach(set -> set.remove(session));
    }

    public void broadcastRoomEvent(UUID roomId, String eventType, Map<String, Object> payload) {
        Set<WebSocketSession> targets = roomSessions.get(roomId);
        if (targets == null || targets.isEmpty()) {
            return;
        }
        sendToSessions(targets, buildEnvelope(eventType, payload));
    }

    public void broadcastCounselorTriageEvent(String eventType, Map<String, Object> payload) {
        if (counselorTriageSessions.isEmpty()) {
            return;
        }
        sendToSessions(counselorTriageSessions, buildEnvelope(eventType, payload));
    }

    public void sendToUser(UUID userId, String eventType, Map<String, Object> payload) {
        Set<WebSocketSession> targets = userSessions.get(userId);
        if (targets == null || targets.isEmpty()) {
            return;
        }
        sendToSessions(targets, buildEnvelope(eventType, payload));
    }

    private String buildEnvelope(String eventType, Map<String, Object> payload) {
        Map<String, Object> envelope = new LinkedHashMap<>();
        envelope.put("type", eventType);
        envelope.put("timestamp", Instant.now().toString());
        envelope.put("payload", payload);
        return toJson(envelope);
    }

    private void sendToSessions(Set<WebSocketSession> sessions, String json) {
        TextMessage msg = new TextMessage(json);
        for (WebSocketSession session : sessions) {
            if (!session.isOpen()) {
                sessions.remove(session);
                continue;
            }
            try {
                synchronized (session) {
                    session.sendMessage(msg);
                }
            } catch (IOException ex) {
                log.debug("Failed to deliver WebSocket event to session {}: {}", session.getId(), ex.getMessage());
                sessions.remove(session);
            }
        }
    }

    private String toJson(Object value) {
        if (value == null) return "null";
        if (value instanceof Boolean || value instanceof Number) return value.toString();
        if (value instanceof String s) return quote(s);
        if (value instanceof Enum<?> e) return quote(e.name());
        if (value instanceof UUID || value instanceof Instant) return quote(value.toString());
        if (value instanceof Map<?, ?> map) {
            StringBuilder sb = new StringBuilder("{");
            boolean first = true;
            for (Map.Entry<?, ?> entry : map.entrySet()) {
                if (!first) sb.append(",");
                first = false;
                sb.append(quote(String.valueOf(entry.getKey()))).append(":").append(toJson(entry.getValue()));
            }
            return sb.append("}").toString();
        }
        if (value instanceof Collection<?> col) {
            StringBuilder sb = new StringBuilder("[");
            boolean first = true;
            for (Object item : col) {
                if (!first) sb.append(",");
                first = false;
                sb.append(toJson(item));
            }
            return sb.append("]").toString();
        }
        return quote(value.toString());
    }

    private String quote(String s) {
        StringBuilder sb = new StringBuilder("\"");
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"' -> sb.append("\\\"");
                case '\\' -> sb.append("\\\\");
                case '\b' -> sb.append("\\b");
                case '\f' -> sb.append("\\f");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                case '\t' -> sb.append("\\t");
                default -> {
                    if (c < 0x20) {
                        sb.append(String.format("\\u%04x", (int) c));
                    } else {
                        sb.append(c);
                    }
                }
            }
        }
        return sb.append("\"").toString();
    }
}
