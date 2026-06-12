package com.movie.iamservice.dto.response;

import com.movie.iamservice.enums.AccountStatus;
import com.movie.iamservice.enums.RoleName;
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
