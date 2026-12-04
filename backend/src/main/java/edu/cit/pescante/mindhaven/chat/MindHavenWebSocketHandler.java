package edu.cit.pescante.mindhaven.chat;

import edu.cit.pescante.mindhaven.security.AuthenticatedUser;
import edu.cit.pescante.mindhaven.security.JwtService;
import edu.cit.pescante.mindhaven.user.Role;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.TextWebSocketHandler;
import org.springframework.web.util.UriComponentsBuilder;

import java.net.URI;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

@Component
public class MindHavenWebSocketHandler extends TextWebSocketHandler {

    private final JwtService jwtService;
    private final RealtimeEventHub eventHub;

    public MindHavenWebSocketHandler(JwtService jwtService, RealtimeEventHub eventHub) {
        this.jwtService = jwtService;
        this.eventHub = eventHub;
    }

    @Override
    public void afterConnectionEstablished(WebSocketSession session) throws Exception {
        URI uri = session.getUri();
        if (uri == null) {
            session.close(CloseStatus.POLICY_VIOLATION);
            return;
        }

        Map<String, String> params = UriComponentsBuilder.fromUri(uri).build().getQueryParams().toSingleValueMap();
        String token = params.get("token");
        if (token == null || token.isBlank()) {
            session.close(CloseStatus.POLICY_VIOLATION.withReason("Missing authentication token"));
            return;
        }

        Optional<AuthenticatedUser> userOpt = jwtService.parseAccessToken(token);
        if (userOpt.isEmpty()) {
            session.close(CloseStatus.POLICY_VIOLATION.withReason("Invalid or expired authentication token"));
            return;
        }

        AuthenticatedUser user = userOpt.get();
        String channel = params.getOrDefault("channel", "room");

        eventHub.registerUserSession(user.id(), session);

        if ("triage".equalsIgnoreCase(channel)) {
            if (user.role() != Role.ROLE_COUNSELOR && user.role() != Role.ROLE_ADMIN) {
                session.close(CloseStatus.POLICY_VIOLATION.withReason("Forbidden triage channel"));
                return;
            }
            eventHub.registerCounselorTriageSession(session);
            session.sendMessage(new TextMessage("{\"type\":\"CONNECTED\",\"channel\":\"triage\"}"));
            return;
        }

        String roomIdParam = params.get("roomId");
        if (roomIdParam != null && !roomIdParam.isBlank()) {
            try {
                UUID roomId = UUID.fromString(roomIdParam);
                eventHub.registerRoomSession(roomId, session);
                session.sendMessage(new TextMessage("{\"type\":\"CONNECTED\",\"channel\":\"room\",\"roomId\":\"" + roomId + "\"}"));
            } catch (IllegalArgumentException ex) {
                session.close(CloseStatus.BAD_DATA.withReason("Invalid roomId"));
            }
        } else {
            session.sendMessage(new TextMessage("{\"type\":\"CONNECTED\",\"channel\":\"user\"}"));
        }
    }

    @Override
    protected void handleTextMessage(WebSocketSession session, TextMessage message) throws Exception {
        if ("ping".equalsIgnoreCase(message.getPayload())) {
            session.sendMessage(new TextMessage("{\"type\":\"PONG\"}"));
        }
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        eventHub.unregister(session);
    }

    @Override
    public void handleTransportError(WebSocketSession session, Throwable exception) {
        eventHub.unregister(session);
    }
}
