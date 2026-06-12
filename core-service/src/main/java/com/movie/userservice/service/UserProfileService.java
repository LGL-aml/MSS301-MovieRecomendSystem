package com.movie.userservice.service;

import com.movie.userservice.dto.request.CreateUserProfileRequest;
import com.movie.userservice.dto.request.UpdateUserProfileRequest;
import com.movie.userservice.dto.request.UpdateUserStatusRequest;
import com.movie.userservice.dto.response.AdminUserStatsResponse;
import com.movie.userservice.dto.response.UserProfileResponse;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.UUID;

public interface UserProfileService {
    UserProfileResponse createProfile(CreateUserProfileRequest request);
    UserProfileResponse getProfileByAccountId(UUID accountId);
    UserProfileResponse updateProfile(UUID accountId, UpdateUserProfileRequest request);
    UserProfileResponse updateStatus(UUID accountId, UpdateUserStatusRequest request);
    Page<UserProfileResponse> getAllUsers(Pageable pageable);
    Page<UserProfileResponse> searchUsers(String keyword, Pageable pageable);
    AdminUserStatsResponse getAdminStats();
}
