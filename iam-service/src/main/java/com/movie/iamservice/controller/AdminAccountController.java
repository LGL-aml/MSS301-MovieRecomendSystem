package com.movie.iamservice.controller;

import com.movie.iamservice.dto.request.AdminCreateAccountRequest;
import com.movie.iamservice.dto.request.RegisterRequest;
import com.movie.iamservice.dto.request.UpdateStatusRequest;
import com.movie.iamservice.dto.response.ApiResponse;
import com.movie.iamservice.dto.response.RegisterResponse;
import com.movie.iamservice.service.AuthService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/iam/admin/accounts")
@RequiredArgsConstructor
@Tag(name = "Admin Account Management", description = "Admin API for account management")
public class AdminAccountController {

    private final AuthService authService;

    @PostMapping
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Create account (ADMIN only)")
    public ResponseEntity<ApiResponse<RegisterResponse>> createAccount(
            @Valid @RequestBody AdminCreateAccountRequest request
    ) {
        RegisterResponse response = authService.createAccountByAdmin(request);
        return ResponseEntity.ok(ApiResponse.success(response, "User created successfully"));
    }

    @PutMapping("/{id}/status")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Update account status (ADMIN only)")
    public ResponseEntity<ApiResponse<Void>> updateStatus(
            @PathVariable UUID id,
            @RequestBody UpdateStatusRequest request
    ) {
        authService.updateAccountStatus(id, request.getStatus());
        return ResponseEntity.ok(ApiResponse.success(null, "Account status updated successfully"));
    }
}
