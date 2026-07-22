package com.movie.userservice.dto.request;

import com.movie.userservice.enums.UserRole;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.UUID;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CreateUserProfileRequest {
    
    @NotNull(message = "AccountId is required")
    private UUID accountId;

    @NotBlank(message = "Email is required")
    @Email(message = "Email is not valid")
    private String email;

    @NotBlank(message = "Full name is required")
    private String fullName;

    /** Vai trò cao nhất suy ra từ Keycloak (tuỳ chọn; mặc định USER). */
    private UserRole role;
}
