package com.movie.identityservice.domain.port;

import java.util.UUID;

public interface IdentityProviderPort {

    UUID createUser(String email, String password, String fullName);

    void assignRealmRole(UUID userId, String roleName);

    void setUserEnabled(UUID userId, boolean enabled);

    void revokeSession(String sessionId);

    void logoutUser(UUID userId);

    /**
     * Trigger a password-reset email via the identity provider. Must be safe against
     * user enumeration: unknown emails are ignored silently.
     */
    void sendPasswordResetEmail(String email);
}
