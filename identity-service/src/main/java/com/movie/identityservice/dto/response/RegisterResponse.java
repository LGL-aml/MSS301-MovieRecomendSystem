package com.movie.identityservice.dto.response;

import com.movie.identityservice.enums.AccountStatus;
import com.movie.identityservice.enums.RoleName;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.UUID;
import java.util.Set;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RegisterResponse {
    private UUID accountId;
    private String email;
    private String fullName;
    private AccountStatus status;
    private String generatedPassword;
    private Set<RoleName> roles;
}
