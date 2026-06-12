package com.movie.userservice.service.impl;

import com.movie.userservice.dto.request.AdminUpdateUserRequest;
import com.movie.userservice.dto.request.CreateUserProfileRequest;
import com.movie.userservice.dto.request.UpdateUserProfileRequest;
import com.movie.userservice.dto.request.UpdateUserStatusRequest;
import com.movie.userservice.dto.response.AdminUserStatsResponse;
import com.movie.userservice.dto.response.UserStatusCountProjection;
import com.movie.userservice.dto.response.UserProfileResponse;
import com.movie.userservice.entity.UserProfile;
import com.movie.userservice.enums.Gender;
import com.movie.userservice.enums.UserStatus;
import com.movie.userservice.exception.AppException;
import com.movie.userservice.exception.ErrorCode;
import com.movie.userservice.mapper.UserProfileMapper;
import com.movie.userservice.repository.UserProfileRepository;
import com.movie.userservice.service.UserProfileService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.EnumMap;
import java.util.Map;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class UserProfileServiceImpl implements UserProfileService {

    private final UserProfileRepository userProfileRepository;
    private final UserProfileMapper userProfileMapper;

    @Override
    @Transactional
    public UserProfileResponse createProfile(CreateUserProfileRequest request) {
        if (userProfileRepository.existsByAccountId(request.getAccountId()) || 
            userProfileRepository.existsByEmail(request.getEmail())) {
            throw new AppException(ErrorCode.USER_EXISTED);
        }

        UserProfile userProfile = userProfileMapper.toEntity(request);
        userProfile.setStatus(UserStatus.ACTIVE);
        userProfile.setGender(Gender.UNKNOWN);
        
        UserProfile savedProfile = userProfileRepository.save(userProfile);
        return userProfileMapper.toResponse(savedProfile);
    }

    @Override
    public UserProfileResponse getProfileByAccountId(UUID accountId) {
        UserProfile userProfile = userProfileRepository.findByAccountId(accountId)
                .orElseThrow(() -> new AppException(ErrorCode.USER_NOT_FOUND));
        return userProfileMapper.toResponse(userProfile);
    }

    @Override
    @Transactional
    public UserProfileResponse updateProfile(UUID accountId, UpdateUserProfileRequest request) {
        UserProfile userProfile = userProfileRepository.findByAccountId(accountId)
                .orElseThrow(() -> new AppException(ErrorCode.USER_NOT_FOUND));

        userProfileMapper.updateEntityFromRequest(request, userProfile);
        
        UserProfile updatedProfile = userProfileRepository.save(userProfile);
        return userProfileMapper.toResponse(updatedProfile);
    }

    @Override
    @Transactional
    public UserProfileResponse updateStatus(UUID accountId, UpdateUserStatusRequest request) {
        UserProfile userProfile = userProfileRepository.findByAccountId(accountId)
                .orElseThrow(() -> new AppException(ErrorCode.USER_NOT_FOUND));

        userProfile.setStatus(request.getStatus());
        
        UserProfile updatedProfile = userProfileRepository.save(userProfile);
        return userProfileMapper.toResponse(updatedProfile);
    }

    @Override
    @Transactional
    public UserProfileResponse updateProfileByAdmin(UUID accountId, AdminUpdateUserRequest request) {
        UserProfile userProfile = userProfileRepository.findByAccountId(accountId)
                .orElseThrow(() -> new AppException(ErrorCode.USER_NOT_FOUND));

        userProfile.setFullName(request.getFullName().trim());
        userProfile.setAvatarUrl(normalizeNullableText(request.getAvatarUrl()));
        userProfile.setBio(normalizeNullableText(request.getBio()));
        userProfile.setPhone(normalizeNullableText(request.getPhone()));
        userProfile.setDateOfBirth(request.getDateOfBirth());
        userProfile.setGender(request.getGender());
        userProfile.setStatus(request.getStatus());

        UserProfile updatedProfile = userProfileRepository.save(userProfile);
        return userProfileMapper.toResponse(updatedProfile);
    }

    @Override
    public Page<UserProfileResponse> getAllUsers(Pageable pageable) {
        return userProfileRepository.findAll(pageable)
                .map(userProfileMapper::toResponse);
    }

    @Override
    public Page<UserProfileResponse> getAdminUsers(String keyword, UserStatus status, Pageable pageable) {
        String normalizedKeyword = keyword == null ? "" : keyword.trim();
        return userProfileRepository.findForAdmin(normalizedKeyword, status, pageable)
                .map(userProfileMapper::toResponse);
    }

    @Override
    public Page<UserProfileResponse> searchUsers(String keyword, Pageable pageable) {
        return userProfileRepository.searchByKeyword(keyword, pageable)
                .map(userProfileMapper::toResponse);
    }

    @Override
    public AdminUserStatsResponse getAdminStats() {
        Map<UserStatus, Long> countsByStatus = new EnumMap<>(UserStatus.class);
        for (UserStatusCountProjection row : userProfileRepository.countGroupedByStatus()) {
            countsByStatus.put(row.getStatus(), row.getCount());
        }

        return AdminUserStatsResponse.builder()
                .total(userProfileRepository.count())
                .active(countsByStatus.getOrDefault(UserStatus.ACTIVE, 0L))
                .inactive(countsByStatus.getOrDefault(UserStatus.INACTIVE, 0L))
                .banned(countsByStatus.getOrDefault(UserStatus.BANNED, 0L))
                .build();
    }

    private String normalizeNullableText(String value) {
        if (value == null) {
            return null;
        }

        String normalized = value.trim();
        return normalized.isEmpty() ? null : normalized;
    }
}
