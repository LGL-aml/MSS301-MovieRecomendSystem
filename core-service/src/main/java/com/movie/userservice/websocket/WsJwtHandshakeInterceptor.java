package com.movie.userservice.websocket;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.WebSocketHandler;
import org.springframework.web.socket.server.HandshakeInterceptor;
import org.springframework.web.util.UriComponentsBuilder;

import java.util.Map;
import java.util.UUID;

/**
 * Authenticates the WebSocket handshake. Browsers cannot set an Authorization
 * header on the WebSocket API, so the Keycloak access token is passed as a
 * {@code token} query parameter and validated with the same JwtDecoder used by
 * the resource server. On success the account id (JWT subject) is stored in
 * the session attributes.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class WsJwtHandshakeInterceptor implements HandshakeInterceptor {

    private final JwtDecoder jwtDecoder;

    @Override
    public boolean beforeHandshake(ServerHttpRequest request, ServerHttpResponse response,
                                   WebSocketHandler wsHandler, Map<String, Object> attributes) {
        String token = UriComponentsBuilder.fromUri(request.getURI())
                .build()
                .getQueryParams()
                .getFirst("token");

        if (token == null || token.isBlank()) {
            log.debug("WebSocket handshake rejected: missing token");
            return false;
        }

        try {
            Jwt jwt = jwtDecoder.decode(token);
            attributes.put(NotificationWebSocketHandler.ACCOUNT_ID_ATTR, UUID.fromString(jwt.getSubject()));
            return true;
        } catch (Exception e) {
            log.debug("WebSocket handshake rejected: invalid token ({})", e.getMessage());
            return false;
        }
    }

    @Override
    public void afterHandshake(ServerHttpRequest request, ServerHttpResponse response,
                               WebSocketHandler wsHandler, Exception exception) {
        // no-op
    }
}
