package com.movie.identityservice.application;

import com.movie.identityservice.domain.port.IdentityProviderPort;
import com.movie.identityservice.domain.port.UserEventPublisherPort;
import com.movie.identityservice.enums.AccountStatus;
import com.movie.identityservice.exception.AppException;
import com.movie.identityservice.exception.ErrorCode;
import com.movie.identityservice.kafka.event.UserStatusChangedEvent;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.UUID;

@Service
@RequiredArgsConstructor
public class UpdateUserStatusUseCase {

    private final IdentityProviderPort identityProvider;
    private final UserEventPublisherPort eventPublisher;

    public void execute(UUID accountId, String statusStr) {
        AccountStatus newStatus;
        try {
            newStatus = AccountStatus.valueOf(statusStr.toUpperCase());
        } catch (IllegalArgumentException e) {
            throw new AppException(ErrorCode.INVALID_STATUS);
        }

        boolean enabled = newStatus == AccountStatus.ACTIVE;
        identityProvider.setUserEnabled(accountId, enabled);

        eventPublisher.publishUserStatusChanged(UserStatusChangedEvent.builder()
                .accountId(accountId)
                .status(newStatus.name())
                .build());
    }
}
