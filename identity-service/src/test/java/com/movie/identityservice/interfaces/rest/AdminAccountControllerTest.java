package com.movie.identityservice.interfaces.rest;

import com.movie.identityservice.application.CreateAccountByAdminUseCase;
import com.movie.identityservice.application.UpdateUserStatusUseCase;
import com.movie.identityservice.domain.port.IdentityProviderPort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class AdminAccountControllerTest {

    @Mock
    private CreateAccountByAdminUseCase createAccountByAdminUseCase;
    @Mock
    private UpdateUserStatusUseCase updateUserStatusUseCase;
    @Mock
    private IdentityProviderPort identityProviderPort;

    private AdminAccountController controller;

    @BeforeEach
    void setUp() {
        controller = new AdminAccountController(
                createAccountByAdminUseCase,
                updateUserStatusUseCase,
                identityProviderPort);
    }

    @Test
    void revokeSessionDelegatesToIdentityProvider() {
        var response = controller.revokeSession("session-123");

        assertTrue(response.getBody().isSuccess());
        verify(identityProviderPort).revokeSession("session-123");
    }

    @Test
    void logoutUserDelegatesToIdentityProvider() {
        UUID userId = UUID.randomUUID();

        var response = controller.logoutUser(userId);

        assertTrue(response.getBody().isSuccess());
        verify(identityProviderPort).logoutUser(userId);
    }
}
