package com.movie.userservice.controller;

import com.movie.userservice.dto.request.AdminUpdateUserRequest;
import com.movie.userservice.dto.request.UpdateUserProfileRequest;
import com.movie.userservice.dto.request.UpdateUserStatusRequest;
import com.movie.userservice.dto.response.AdminUserStatsResponse;
import com.movie.userservice.dto.response.ApiResponse;
import com.movie.userservice.dto.response.UserProfileResponse;
import com.movie.userservice.enums.UserStatus;
import com.movie.userservice.service.UserProfileService;
import com.movie.userservice.util.JwtUserContext;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/users")
@RequiredArgsConstructor
@Tag(name = "User Profile", description = "User Profile management APIs")
public class UserProfileController {

    private final UserProfileService userProfileService;

    @GetMapping("/me")
    @Operation(summary = "Get current user profile")
    public ResponseEntity<ApiResponse<UserProfileResponse>> getMyProfile() {
        UUID accountId = JwtUserContext.getCurrentAccountId();
        UserProfileResponse response;
        try {
            response = userProfileService.getProfileByAccountId(accountId);
        } catch (com.movie.userservice.exception.AppException e) {
            if (e.getErrorCode() == com.movie.userservice.exception.ErrorCode.USER_NOT_FOUND) {
                JwtUserContext.UserClaims claims = JwtUserContext.getCurrentUserClaims();
                com.movie.userservice.dto.request.CreateUserProfileRequest createRequest = com.movie.userservice.dto.request.CreateUserProfileRequest.builder()
                        .accountId(claims.getAccountId())
                        .email(claims.getEmail() != null ? claims.getEmail() : "no-email@lauphim.com")
                        .fullName(claims.getFullName() != null && !claims.getFullName().isEmpty() ? claims.getFullName() : "LauPhim User")
                        .build();
                response = userProfileService.createProfile(createRequest);
            } else {
                throw e;
            }
        }
        return ResponseEntity.ok(ApiResponse.success(response, "Success"));
    }

    @GetMapping("/{accountId}")
    @Operation(summary = "Get user profile by account ID")
    public ResponseEntity<ApiResponse<UserProfileResponse>> getProfile(@PathVariable UUID accountId) {
        JwtUserContext.verifySelfOrAdmin(accountId);
        UserProfileResponse response = userProfileService.getProfileByAccountId(accountId);
        return ResponseEntity.ok(ApiResponse.success(response, "Success"));
    }

    @PutMapping("/{accountId}")
    @Operation(summary = "Update user profile")
    public ResponseEntity<ApiResponse<UserProfileResponse>> updateProfile(
            @PathVariable UUID accountId,
            @Valid @RequestBody UpdateUserProfileRequest request) {
        JwtUserContext.verifySelfOnly(accountId);
        UserProfileResponse response = userProfileService.updateProfile(accountId, request);
        return ResponseEntity.ok(ApiResponse.success(response, "Profile updated successfully"));
    }

    @PatchMapping("/{accountId}/status")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Update user status (Admin only)")
    public ResponseEntity<ApiResponse<UserProfileResponse>> updateStatus(
            @PathVariable UUID accountId,
            @Valid @RequestBody UpdateUserStatusRequest request) {
        UserProfileResponse response = userProfileService.updateStatus(accountId, request);
        return ResponseEntity.ok(ApiResponse.success(response, "Status updated successfully"));
    }

    @GetMapping
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Get all users with pagination")
    public ResponseEntity<ApiResponse<Page<UserProfileResponse>>> getAllUsers(Pageable pageable) {
        Page<UserProfileResponse> response = userProfileService.getAllUsers(pageable);
        return ResponseEntity.ok(ApiResponse.success(response, "Success"));
    }

    @GetMapping("/admin/profiles")
    @Operation(summary = "Get all users for admin dashboard")
    public ResponseEntity<ApiResponse<Page<UserProfileResponse>>> getAdminProfiles(
            @RequestParam(defaultValue = "") String keyword,
            @RequestParam(required = false) UserStatus status,
            Pageable pageable) {
        JwtUserContext.verifyAdminRole();
        Page<UserProfileResponse> response = userProfileService.getAdminUsers(keyword, status, pageable);
        return ResponseEntity.ok(ApiResponse.success(response, "Success"));
    }

    @GetMapping("/admin/profiles/{accountId}")
    @Operation(summary = "Get one user profile for admin dashboard")
    public ResponseEntity<ApiResponse<UserProfileResponse>> getAdminProfile(@PathVariable UUID accountId) {
        JwtUserContext.verifyAdminRole();
        UserProfileResponse response = userProfileService.getProfileByAccountId(accountId);
        return ResponseEntity.ok(ApiResponse.success(response, "Success"));
    }

    @PutMapping("/admin/profiles/{accountId}")
    @Operation(summary = "Update one user profile for admin dashboard")
    public ResponseEntity<ApiResponse<UserProfileResponse>> updateAdminProfile(
            @PathVariable UUID accountId,
            @Valid @RequestBody AdminUpdateUserRequest request) {
        JwtUserContext.verifyAdminRole();
        UserProfileResponse response = userProfileService.updateProfileByAdmin(accountId, request);
        return ResponseEntity.ok(ApiResponse.success(response, "User updated successfully"));
    }

    @GetMapping("/admin/stats")
    @Operation(summary = "Get user statistics for admin dashboard")
    public ResponseEntity<ApiResponse<AdminUserStatsResponse>> getAdminStats() {
        JwtUserContext.verifyAdminRole();
        AdminUserStatsResponse response = userProfileService.getAdminStats();
        return ResponseEntity.ok(ApiResponse.success(response, "Success"));
    }

    @GetMapping("/search")
    @Operation(summary = "Search users by keyword")
    public ResponseEntity<ApiResponse<Page<UserProfileResponse>>> searchUsers(
            @RequestParam String keyword,
            Pageable pageable) {
        JwtUserContext.verifyAdminRole();
        Page<UserProfileResponse> response = userProfileService.searchUsers(keyword, pageable);
        return ResponseEntity.ok(ApiResponse.success(response, "Success"));
    }
}
