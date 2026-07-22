package com.movie.identityservice.infrastructure.keycloak;

import com.fasterxml.jackson.databind.JsonNode;
import com.movie.identityservice.domain.port.IdentityProviderPort;
import com.movie.identityservice.exception.AppException;
import com.movie.identityservice.exception.ErrorCode;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@Component
@Slf4j
public class KeycloakIdentityAdapter implements IdentityProviderPort {

    private final RestClient restClient = RestClient.create();

    @Value("${keycloak.server-url}")
    private String serverUrl;

    @Value("${keycloak.realm}")
    private String realm;

    @Value("${keycloak.client-id}")
    private String clientId;

    @Value("${keycloak.client-secret}")
    private String clientSecret;

    @Value("${keycloak.admin-username:admin}")
    private String adminUsername;

    @Value("${keycloak.admin-password:admin}")
    private String adminPassword;

    @Value("${keycloak.auth-mode:service-account}")
    private String authMode;

    @Override
    public UUID createUser(String email, String password, String fullName) {
        String[] nameParts = splitName(fullName);
        Map<String, Object> body = Map.of(
                "username", email,
                "email", email,
                "firstName", nameParts[0],
                "lastName", nameParts[1],
                "enabled", true,
                "emailVerified", true,
                "credentials", List.of(Map.of(
                        "type", "password",
                        "value", password,
                        "temporary", false
                ))
        );

        try {
            restClient.post()
                    .uri(serverUrl + "/admin/realms/" + realm + "/users")
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + getAdminAccessToken())
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(body)
                    .retrieve()
                    .toBodilessEntity();

            return findUserIdByEmail(email);
        } catch (HttpClientErrorException.Conflict e) {
            throw new AppException(ErrorCode.USER_EXISTED);
        } catch (HttpClientErrorException e) {
            log.error("Failed to create Keycloak user: {}", e.getResponseBodyAsString());
            throw new AppException(ErrorCode.INTERNAL_SERVER_ERROR);
        }
    }

    @Override
    public void assignRealmRole(UUID userId, String roleName) {
        JsonNode role = restClient.get()
                .uri(serverUrl + "/admin/realms/" + realm + "/roles/" + roleName)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + getAdminAccessToken())
                .retrieve()
                .body(JsonNode.class);

        restClient.post()
                .uri(serverUrl + "/admin/realms/" + realm + "/users/" + userId + "/role-mappings/realm")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + getAdminAccessToken())
                .contentType(MediaType.APPLICATION_JSON)
                .body(List.of(role))
                .retrieve()
                .toBodilessEntity();
    }

    @Override
    public void setUserEnabled(UUID userId, boolean enabled) {
        restClient.put()
                .uri(serverUrl + "/admin/realms/" + realm + "/users/" + userId)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + getAdminAccessToken())
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("enabled", enabled))
                .retrieve()
                .toBodilessEntity();
    }

    @Override
    public void revokeSession(String sessionId) {
        if (sessionId == null || !sessionId.matches("[A-Za-z0-9._-]{1,200}")) {
            throw new AppException(ErrorCode.INTERNAL_SERVER_ERROR);
        }
        restClient.delete()
                .uri(serverUrl + "/admin/realms/" + realm + "/sessions/" + sessionId)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + getAdminAccessToken())
                .retrieve()
                .toBodilessEntity();
        log.info("Revoked Keycloak session {}", sessionId);
    }

    @Override
    public void logoutUser(UUID userId) {
        restClient.post()
                .uri(serverUrl + "/admin/realms/" + realm + "/users/" + userId + "/logout")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + getAdminAccessToken())
                .retrieve()
                .toBodilessEntity();
        log.info("Revoked every Keycloak session for user {}", userId);
    }

    @Override
    public void sendPasswordResetEmail(String email) {
        UUID userId;
        try {
            userId = findUserIdByEmail(email);
        } catch (AppException e) {
            // Unknown email — ignore silently to avoid user enumeration.
            log.info("Password reset requested for a non-existent email; ignoring.");
            return;
        }
        try {
            restClient.put()
                    .uri(serverUrl + "/admin/realms/" + realm + "/users/" + userId + "/execute-actions-email")
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + getAdminAccessToken())
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(List.of("UPDATE_PASSWORD"))
                    .retrieve()
                    .toBodilessEntity();
            log.info("Triggered Keycloak UPDATE_PASSWORD email for user {}", userId);
        } catch (Exception e) {
            // Most commonly the realm has no SMTP configured in a local demo — do not
            // leak this to the caller; the endpoint still returns a generic success.
            log.warn("Could not send Keycloak reset email (is realm SMTP configured?): {}", e.getMessage());
        }
    }

    private UUID findUserIdByEmail(String email) {
        JsonNode users = restClient.get()
                .uri(serverUrl + "/admin/realms/" + realm + "/users?email=" + email + "&exact=true")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + getAdminAccessToken())
                .retrieve()
                .body(JsonNode.class);

        if (users == null || !users.isArray() || users.isEmpty()) {
            throw new AppException(ErrorCode.USER_NOT_FOUND);
        }
        return UUID.fromString(users.get(0).get("id").asText());
    }

    private String getAdminAccessToken() {
        if ("admin".equalsIgnoreCase(authMode)) {
            return requestToken(Map.of(
                    "grant_type", "password",
                    "client_id", "admin-cli",
                    "username", adminUsername,
                    "password", adminPassword
            ), serverUrl + "/realms/master/protocol/openid-connect/token");
        }

        return requestToken(Map.of(
                "grant_type", "client_credentials",
                "client_id", clientId,
                "client_secret", clientSecret
        ), serverUrl + "/realms/" + realm + "/protocol/openid-connect/token");
    }

    private String requestToken(Map<String, String> params, String tokenUri) {
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        params.forEach(form::add);

        @SuppressWarnings("unchecked")
        Map<String, Object> response = restClient.post()
                .uri(tokenUri)
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .body(form)
                .retrieve()
                .body(Map.class);

        if (response == null || response.get("access_token") == null) {
            throw new AppException(ErrorCode.INTERNAL_SERVER_ERROR);
        }
        return response.get("access_token").toString();
    }

    private String[] splitName(String fullName) {
        if (fullName == null || fullName.isBlank()) {
            return new String[]{"User", ""};
        }
        String trimmed = fullName.trim();
        int space = trimmed.indexOf(' ');
        if (space < 0) {
            return new String[]{trimmed, ""};
        }
        return new String[]{trimmed.substring(0, space), trimmed.substring(space + 1)};
    }
}
