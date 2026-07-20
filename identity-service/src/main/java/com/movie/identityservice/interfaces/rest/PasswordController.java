package com.movie.identityservice.interfaces.rest;

import com.movie.identityservice.domain.port.IdentityProviderPort;
import com.movie.identityservice.dto.request.ForgotPasswordRequest;
import com.movie.identityservice.dto.response.ApiResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/identity")
@RequiredArgsConstructor
@Tag(name = "Identity Password", description = "Password reset APIs")
public class PasswordController {

    private final IdentityProviderPort identityProvider;

    @PostMapping("/forgot-password")
    @Operation(summary = "Send a password-reset email (Keycloak UPDATE_PASSWORD action)")
    public ResponseEntity<ApiResponse<Void>> forgotPassword(@Valid @RequestBody ForgotPasswordRequest request) {
        identityProvider.sendPasswordResetEmail(request.email());
        // Always generic: never reveal whether the email exists.
        return ResponseEntity.ok(ApiResponse.success(null,
                "Nếu email tồn tại trong hệ thống, chúng tôi đã gửi liên kết đặt lại mật khẩu."));
    }
}
