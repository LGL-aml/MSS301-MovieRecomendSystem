package com.movie.identityservice.application;

import com.movie.identityservice.domain.port.IdentityProviderPort;
import com.movie.identityservice.domain.port.UserEventPublisherPort;
import com.movie.identityservice.dto.request.RegisterRequest;
import com.movie.identityservice.dto.response.RegisterResponse;
import com.movie.identityservice.enums.AccountStatus;
import com.movie.identityservice.enums.RoleName;
import com.movie.identityservice.kafka.event.UserRegisteredEvent;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.Set;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class RegisterUserUseCase {

    private final IdentityProviderPort identityProvider;
    private final UserEventPublisherPort eventPublisher;

    public RegisterResponse execute(RegisterRequest request) {
        UUID userId = identityProvider.createUser(
                request.getEmail(),
                request.getPassword(),
                request.getFullName()
        );
        identityProvider.assignRealmRole(userId, RoleName.USER.name());

        eventPublisher.publishUserRegistered(UserRegisteredEvent.builder()
                .accountId(userId)
                .email(request.getEmail())
                .fullName(request.getFullName())
                .role(RoleName.USER.name())
                .createdAt(LocalDateTime.now())
                .build());

        return RegisterResponse.builder()
                .accountId(userId)
                .email(request.getEmail())
                .fullName(request.getFullName())
                .status(AccountStatus.ACTIVE)
                .roles(Set.of(RoleName.USER))
                .build();
    }
}
