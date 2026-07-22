package com.movie.identityservice.application;

import com.movie.identityservice.domain.port.IdentityProviderPort;
import com.movie.identityservice.domain.port.UserEventPublisherPort;
import com.movie.identityservice.dto.request.AdminCreateAccountRequest;
import com.movie.identityservice.dto.response.RegisterResponse;
import com.movie.identityservice.enums.AccountStatus;
import com.movie.identityservice.enums.RoleName;
import com.movie.identityservice.kafka.event.UserRegisteredEvent;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.Locale;
import java.security.SecureRandom;
import java.util.Set;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class CreateAccountByAdminUseCase {

    private static final String PASSWORD_CHARS = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789";
    private static final int GENERATED_PASSWORD_LENGTH = 12;
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private final IdentityProviderPort identityProvider;
    private final UserEventPublisherPort eventPublisher;

    public RegisterResponse execute(AdminCreateAccountRequest request) {
        String generatedPassword = generateDefaultPassword(request.getFullName());
        UUID userId = identityProvider.createUser(
                request.getEmail(),
                generatedPassword,
                request.getFullName()
        );

        Set<RoleName> roles;
        if (request.getRole() == RoleName.ADMIN) {
            identityProvider.assignRealmRole(userId, RoleName.ADMIN.name());
            identityProvider.assignRealmRole(userId, RoleName.USER.name());
            roles = Set.of(RoleName.ADMIN, RoleName.USER);
        } else {
            identityProvider.assignRealmRole(userId, RoleName.USER.name());
            roles = Set.of(RoleName.USER);
        }

        RoleName highestRole = request.getRole() == RoleName.ADMIN ? RoleName.ADMIN : RoleName.USER;
        eventPublisher.publishUserRegistered(UserRegisteredEvent.builder()
                .accountId(userId)
                .email(request.getEmail())
                .fullName(request.getFullName())
                .role(highestRole.name())
                .createdAt(LocalDateTime.now())
                .build());

        return RegisterResponse.builder()
                .accountId(userId)
                .email(request.getEmail())
                .fullName(request.getFullName())
                .status(AccountStatus.ACTIVE)
                .generatedPassword(generatedPassword)
                .roles(roles)
                .build();
    }

    private String generateDefaultPassword(String fullName) {
        String normalizedName = fullName == null ? "User" : fullName.trim();
        String compactName = normalizedName.replaceAll("[^A-Za-z]", "");
        String prefix = compactName.isEmpty() ? "User" : compactName.substring(0, Math.min(4, compactName.length()));
        StringBuilder password = new StringBuilder(prefix.substring(0, 1).toUpperCase(Locale.ROOT))
                .append(prefix.substring(1))
                .append("!23");
        while (password.length() < GENERATED_PASSWORD_LENGTH) {
            password.append(PASSWORD_CHARS.charAt(SECURE_RANDOM.nextInt(PASSWORD_CHARS.length())));
        }
        return password.substring(0, GENERATED_PASSWORD_LENGTH);
    }
}
