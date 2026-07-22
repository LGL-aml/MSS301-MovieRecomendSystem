package com.movie.userservice.client;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.util.UUID;

@Component
@Slf4j
public class IdentitySessionClient {

    private final RestClient restClient = RestClient.create();

    @Value("${IDENTITY_SERVICE_URL:http://localhost:8083}")
    private String identityServiceUrl;

    public boolean revokeSession(String sessionId) {
        if (sessionId == null || sessionId.isBlank()) {
            return true;
        }
        if (!sessionId.matches("[A-Za-z0-9._-]{1,200}")) {
            log.warn("Refused invalid identity session id format");
            return false;
        }
        try {
            restClient.delete()
                    .uri(identityServiceUrl + "/api/identity/admin/accounts/sessions/" + sessionId)
                    .header(HttpHeaders.AUTHORIZATION, bearerToken())
                    .retrieve()
                    .toBodilessEntity();
            return true;
        } catch (Exception exception) {
            log.warn("Could not revoke identity session {}: {}", sessionId, exception.getMessage());
            return false;
        }
    }

    public boolean logoutUser(UUID accountId) {
        try {
            restClient.post()
                    .uri(identityServiceUrl + "/api/identity/admin/accounts/" + accountId + "/logout")
                    .header(HttpHeaders.AUTHORIZATION, bearerToken())
                    .retrieve()
                    .toBodilessEntity();
            return true;
        } catch (Exception exception) {
            log.warn("Could not revoke identity sessions for account {}: {}", accountId, exception.getMessage());
            return false;
        }
    }

    private String bearerToken() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (!(authentication instanceof JwtAuthenticationToken jwtAuthentication)) {
            throw new IllegalStateException("Admin JWT is required for identity session operations");
        }
        return "Bearer " + jwtAuthentication.getToken().getTokenValue();
    }
}
