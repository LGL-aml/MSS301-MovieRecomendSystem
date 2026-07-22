package com.movie.userservice.websocket;

import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.TextWebSocketHandler;

import java.io.IOException;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArraySet;

/**
 * Tracks open notification sockets per account and pushes JSON payloads to
 * every session of a user. The account id is resolved during the handshake
 * (see {@link WsJwtHandshakeInterceptor}) and stored as a session attribute.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class NotificationWebSocketHandler extends TextWebSocketHandler {

    public static final String ACCOUNT_ID_ATTR = "accountId";

    private final ObjectMapper objectMapper;
    private final Map<UUID, Set<WebSocketSession>> sessionsByAccount = new ConcurrentHashMap<>();

    @Override
    public void afterConnectionEstablished(WebSocketSession session) {
        UUID accountId = accountIdOf(session);
        if (accountId == null) {
            closeQuietly(session);
            return;
        }
        sessionsByAccount.computeIfAbsent(accountId, key -> new CopyOnWriteArraySet<>()).add(session);
        log.debug("Notification socket opened for account {} ({} sessions)",
                accountId, sessionsByAccount.get(accountId).size());
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        UUID accountId = accountIdOf(session);
        if (accountId == null) {
            return;
        }
        Set<WebSocketSession> sessions = sessionsByAccount.get(accountId);
        if (sessions != null) {
            sessions.remove(session);
            if (sessions.isEmpty()) {
                sessionsByAccount.remove(accountId, sessions);
            }
        }
    }

    /** Push a payload to every open session of the account. Fail-soft. */
    public void sendToAccount(UUID accountId, Object payload) {
        Set<WebSocketSession> sessions = sessionsByAccount.get(accountId);
        if (sessions == null || sessions.isEmpty()) {
            return;
        }
        String json;
        try {
            json = objectMapper.writeValueAsString(payload);
        } catch (Exception e) {
            log.warn("Failed to serialize websocket payload: {}", e.getMessage());
            return;
        }
        TextMessage message = new TextMessage(json);
        for (WebSocketSession session : sessions) {
            try {
                if (session.isOpen()) {
                    session.sendMessage(message);
                }
            } catch (IOException e) {
                log.debug("Failed to push to a websocket session of {}: {}", accountId, e.getMessage());
                closeQuietly(session);
            }
        }
    }

    private UUID accountIdOf(WebSocketSession session) {
        Object value = session.getAttributes().get(ACCOUNT_ID_ATTR);
        return value instanceof UUID uuid ? uuid : null;
    }

    private void closeQuietly(WebSocketSession session) {
        try {
            session.close(CloseStatus.POLICY_VIOLATION);
        } catch (IOException ignored) {
            // already closed
        }
    }
}
