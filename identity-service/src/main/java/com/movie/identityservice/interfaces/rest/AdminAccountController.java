package com.movie.identityservice.interfaces.rest;

import com.movie.identityservice.application.CreateAccountByAdminUseCase;
import com.movie.identityservice.application.UpdateUserStatusUseCase;
import com.movie.identityservice.dto.request.AdminCreateAccountRequest;
import com.movie.identityservice.dto.request.UpdateStatusRequest;
import com.movie.identityservice.dto.response.ApiResponse;
import com.movie.identityservice.dto.response.RegisterResponse;
import com.movie.identityservice.domain.port.IdentityProviderPort;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/identity/admin/accounts")
@RequiredArgsConstructor
@Tag(name = "Admin Account Management", description = "Admin API for account lifecycle")
public class AdminAccountController {

    private final CreateAccountByAdminUseCase createAccountByAdminUseCase;
    private final UpdateUserStatusUseCase updateUserStatusUseCase;
    private final IdentityProviderPort identityProviderPort;

    @PostMapping
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Create account (ADMIN only)")
    public ResponseEntity<ApiResponse<RegisterResponse>> createAccount(
            @Valid @RequestBody AdminCreateAccountRequest request
    ) {
        RegisterResponse response = createAccountByAdminUseCase.execute(request);
        return ResponseEntity.ok(ApiResponse.success(response, "User created successfully"));
    }

    @PutMapping("/{id}/status")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Update account status (ADMIN only)")
    public ResponseEntity<ApiResponse<Void>> updateStatus(
            @PathVariable UUID id,
            @RequestBody UpdateStatusRequest request
    ) {
        updateUserStatusUseCase.execute(id, request.getStatus());
        return ResponseEntity.ok(ApiResponse.success(null, "Account status updated successfully"));
    }

    @DeleteMapping("/sessions/{sessionId}")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Revoke one Keycloak user session (ADMIN only)")
    public ResponseEntity<ApiResponse<Void>> revokeSession(@PathVariable String sessionId) {
        identityProviderPort.revokeSession(sessionId);
        return ResponseEntity.ok(ApiResponse.success(null, "Session revoked"));
    }

    @PostMapping("/{id}/logout")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Revoke all Keycloak sessions for one user (ADMIN only)")
    public ResponseEntity<ApiResponse<Void>> logoutUser(@PathVariable UUID id) {
        identityProviderPort.logoutUser(id);
        return ResponseEntity.ok(ApiResponse.success(null, "User sessions revoked"));
    }
}
