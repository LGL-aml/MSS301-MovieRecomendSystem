package com.movie.iamservice.service.impl;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.movie.iamservice.config.KeycloakAdminService;
import com.movie.iamservice.dto.request.AdminCreateAccountRequest;
import com.movie.iamservice.dto.request.LoginRequest;
import com.movie.iamservice.dto.request.RefreshTokenRequest;
import com.movie.iamservice.dto.request.RegisterRequest;
import com.movie.iamservice.dto.request.TokenValidationRequest;
import com.movie.iamservice.dto.response.AuthResponse;
import com.movie.iamservice.dto.response.RegisterResponse;
import com.movie.iamservice.dto.response.TokenValidationResponse;
import com.movie.iamservice.enums.AccountStatus;
import com.movie.iamservice.enums.RoleName;
import com.movie.iamservice.exception.AppException;
import com.movie.iamservice.exception.ErrorCode;
import com.movie.iamservice.kafka.event.UserRegisteredEvent;
import com.movie.iamservice.kafka.event.UserStatusChangedEvent;
import com.movie.iamservice.kafka.producer.UserEventProducer;
import com.movie.iamservice.service.AuthService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class AuthServiceImpl implements AuthService {

    private static final String PASSWORD_CHARS = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789";
    private static final int GENERATED_PASSWORD_LENGTH = 12;

    private final KeycloakAdminService keycloakAdminService;
    private final UserEventProducer userEventProducer;
    private final ObjectMapper objectMapper;

    private final RestClient restClient = RestClient.create();

    @Value("${keycloak.server-url}")
    private String serverUrl;

    @Value("${keycloak.realm}")
    private String realm;

    @Value("${keycloak.client-id}")
    private String clientId;

    @Value("${keycloak.client-secret}")
    private String clientSecret;

    @Override
    public RegisterResponse register(RegisterRequest request) {
        String userId = keycloakAdminService.createUser(request.getEmail(), request.getPassword(), request.getFullName());
        keycloakAdminService.assignRealmRole(userId, "USER");

        userEventProducer.sendUserRegisteredEvent(UserRegisteredEvent.builder()
                .accountId(UUID.fromString(userId))
                .email(request.getEmail())
                .fullName(request.getFullName())
                .createdAt(LocalDateTime.now())
                .build());

        return RegisterResponse.builder()
                .accountId(UUID.fromString(userId))
                .email(request.getEmail())
                .fullName(request.getFullName())
                .status(AccountStatus.ACTIVE)
                .roles(Set.of(RoleName.USER))
                .build();
    }

    @Override
    public RegisterResponse createAccountByAdmin(AdminCreateAccountRequest request) {
        String generatedPassword = generateDefaultPassword(request.getFullName());
        String userId = keycloakAdminService.createUser(request.getEmail(), generatedPassword, request.getFullName());

        Set<RoleName> roles;
        if (request.getRole() == RoleName.ADMIN) {
            keycloakAdminService.assignRealmRole(userId, "ADMIN");
            keycloakAdminService.assignRealmRole(userId, "USER");
            roles = Set.of(RoleName.ADMIN, RoleName.USER);
        } else {
            keycloakAdminService.assignRealmRole(userId, "USER");
            roles = Set.of(RoleName.USER);
        }

        userEventProducer.sendUserRegisteredEvent(UserRegisteredEvent.builder()
                .accountId(UUID.fromString(userId))
                .email(request.getEmail())
                .fullName(request.getFullName())
                .createdAt(LocalDateTime.now())
                .build());

        return RegisterResponse.builder()
                .accountId(UUID.fromString(userId))
                .email(request.getEmail())
                .fullName(request.getFullName())
                .status(AccountStatus.ACTIVE)
                .generatedPassword(generatedPassword)
                .roles(roles)
                .build();
    }

    @Override
    public AuthResponse login(LoginRequest request) {
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("grant_type", "password");
        form.add("client_id", clientId);
        form.add("client_secret", clientSecret);
        form.add("username", request.getEmail());
        form.add("password", request.getPassword());
        form.add("scope", "openid email profile");

        try {
            @SuppressWarnings("unchecked")
            Map<String, Object> tokenResponse = restClient.post()
                    .uri(serverUrl + "/realms/" + realm + "/protocol/openid-connect/token")
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .body(form)
                    .retrieve()
                    .body(Map.class);

            return buildAuthResponse(tokenResponse);
        } catch (HttpClientErrorException.Unauthorized e) {
            throw new AppException(ErrorCode.INVALID_PASSWORD);
        } catch (AppException e) {
            throw e;
        } catch (Exception e) {
            log.error("Login failed: {}", e.getMessage());
            throw new AppException(ErrorCode.INTERNAL_SERVER_ERROR);
        }
    }

    @Override
    public AuthResponse refreshToken(RefreshTokenRequest request) {
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("grant_type", "refresh_token");
        form.add("client_id", clientId);
        form.add("client_secret", clientSecret);
        form.add("refresh_token", request.getRefreshToken());

        try {
            @SuppressWarnings("unchecked")
            Map<String, Object> tokenResponse = restClient.post()
                    .uri(serverUrl + "/realms/" + realm + "/protocol/openid-connect/token")
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .body(form)
                    .retrieve()
                    .body(Map.class);

            return buildAuthResponse(tokenResponse);
        } catch (HttpClientErrorException e) {
            throw new AppException(ErrorCode.TOKEN_INVALID);
        } catch (Exception e) {
            log.error("Token refresh failed: {}", e.getMessage());
            throw new AppException(ErrorCode.INTERNAL_SERVER_ERROR);
        }
    }

    @Override
    public TokenValidationResponse validateToken(TokenValidationRequest request) {
        try {
            Map<String, Object> claims = decodeJwtPayload(request.getToken());
            long exp = ((Number) claims.getOrDefault("exp", 0L)).longValue();
            boolean valid = exp > Instant.now().getEpochSecond();
            if (!valid) {
                return TokenValidationResponse.builder().valid(false).build();
            }
            String sub = (String) claims.get("sub");
            String email = (String) claims.get("email");
            Set<String> roles = extractRoles(claims);
            return TokenValidationResponse.builder()
                    .valid(true)
                    .accountId(sub != null ? UUID.fromString(sub) : null)
                    .email(email)
                    .roles(roles)
                    .build();
        } catch (Exception e) {
            return TokenValidationResponse.builder().valid(false).build();
        }
    }

    @Override
    public void updateAccountStatus(UUID accountId, String statusStr) {
        AccountStatus newStatus;
        try {
            newStatus = AccountStatus.valueOf(statusStr.toUpperCase());
        } catch (IllegalArgumentException e) {
            throw new AppException(ErrorCode.INVALID_STATUS);
        }

        boolean enabled = newStatus == AccountStatus.ACTIVE;
        keycloakAdminService.setUserEnabled(accountId.toString(), enabled);

        userEventProducer.sendUserStatusChangedEvent(UserStatusChangedEvent.builder()
                .accountId(accountId)
                .status(newStatus.name())
                .build());
    }

    // ── helpers ──────────────────────────────────────────────────────────────

    private AuthResponse buildAuthResponse(Map<String, Object> tokenResponse) {
        String accessToken = (String) tokenResponse.get("access_token");
        String refreshToken = (String) tokenResponse.get("refresh_token");
        Number expiresIn = (Number) tokenResponse.getOrDefault("expires_in", 3600);

        Map<String, Object> claims = decodeJwtPayload(accessToken);
        String sub = (String) claims.get("sub");
        String email = (String) claims.getOrDefault("email", "");
        Set<String> roles = extractRoles(claims);

        return AuthResponse.builder()
                .accessToken(accessToken)
                .refreshToken(refreshToken)
                .tokenType("Bearer")
                .expiresIn(expiresIn.longValue())
                .accountId(sub != null ? UUID.fromString(sub) : null)
                .email(email)
                .roles(roles)
                .build();
    }

    private Map<String, Object> decodeJwtPayload(String token) {
        try {
            String[] parts = token.split("\\.");
            byte[] decoded = Base64.getUrlDecoder().decode(parts[1]);
            return objectMapper.readValue(decoded, new TypeReference<>() {});
        } catch (Exception e) {
            return Map.of();
        }
    }

    @SuppressWarnings("unchecked")
    private Set<String> extractRoles(Map<String, Object> claims) {
        Object realmAccess = claims.get("realm_access");
        if (realmAccess instanceof Map<?, ?> map) {
            Object roles = map.get("roles");
            if (roles instanceof Collection<?> coll) {
                Set<String> result = new HashSet<>();
                coll.forEach(r -> result.add(r.toString()));
                return result;
            }
        }
        return Set.of();
    }

    private String generateDefaultPassword(String fullName) {
        String normalizedName = fullName == null ? "User" : fullName.trim();
        String compactName = normalizedName.replaceAll("[^A-Za-z]", "");
        String prefix = compactName.isEmpty() ? "User" : compactName.substring(0, Math.min(4, compactName.length()));
        StringBuilder password = new StringBuilder(prefix.substring(0, 1).toUpperCase(Locale.ROOT))
                .append(prefix.substring(1))
                .append("!23");
        Random random = new Random();
        while (password.length() < GENERATED_PASSWORD_LENGTH) {
            password.append(PASSWORD_CHARS.charAt(random.nextInt(PASSWORD_CHARS.length())));
        }
        return password.substring(0, GENERATED_PASSWORD_LENGTH);
    }
}
