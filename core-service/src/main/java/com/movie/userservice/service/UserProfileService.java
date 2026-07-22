package com.movie.userservice.service;

import com.movie.userservice.dto.request.AdminUpdateUserRequest;
import com.movie.userservice.dto.request.CreateUserProfileRequest;
import com.movie.userservice.dto.request.UpdateUserProfileRequest;
import com.movie.userservice.dto.request.UpdateUserStatusRequest;
import com.movie.userservice.dto.response.AdminUserStatsResponse;
import com.movie.userservice.dto.response.UserProfileResponse;
import com.movie.userservice.enums.UserRole;
import com.movie.userservice.enums.UserStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.UUID;

public interface UserProfileService {
    UserProfileResponse createProfile(CreateUserProfileRequest request);
    UserProfileResponse getProfileByAccountId(UUID accountId);
    UserProfileResponse updateProfile(UUID accountId, UpdateUserProfileRequest request);
    UserProfileResponse updateStatus(UUID accountId, UpdateUserStatusRequest request);
    UserProfileResponse updateProfileByAdmin(UUID accountId, AdminUpdateUserRequest request);
    Page<UserProfileResponse> getAllUsers(Pageable pageable);
    Page<UserProfileResponse> getAdminUsers(String keyword, UserStatus status, Pageable pageable);
    Page<UserProfileResponse> searchUsers(String keyword, Pageable pageable);
    AdminUserStatsResponse getAdminStats();

    /** Đồng bộ vai trò của profile theo realm role hiện tại của JWT (dùng khi gọi /me). */
    void refreshRoleIfChanged(UUID accountId, UserRole roleFromJwt);

    /**
     * Đồng bộ trạng thái từ event của identity-service (Kafka).
     * Chạy ngoài security-context nên KHÔNG kiểm tra role/lý do — chỉ cập nhật denormalized status.
     */
    void syncStatusFromIdentity(UUID accountId, UserStatus status);
}
