package com.movie.identityservice.domain.port;

import java.util.UUID;

public interface IdentityProviderPort {

    UUID createUser(String email, String password, String fullName);

    void assignRealmRole(UUID userId, String roleName);

    void setUserEnabled(UUID userId, boolean enabled);
}
