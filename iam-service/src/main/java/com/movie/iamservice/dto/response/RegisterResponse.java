package com.movie.iamservice.dto.response;

import com.movie.iamservice.enums.AccountStatus;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.UUID;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RegisterResponse {
    private UUID accountId;
    private String email;
    private String fullName;
    private AccountStatus status;
}
