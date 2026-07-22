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
import com.movie.userservice.enums.NotificationType;
import com.movie.userservice.enums.UserRole;
import com.movie.userservice.enums.UserStatus;
import com.movie.userservice.exception.AppException;
import com.movie.userservice.exception.ErrorCode;
import com.movie.userservice.mapper.UserProfileMapper;
import com.movie.userservice.repository.UserProfileRepository;
import com.movie.userservice.service.NotificationService;
import com.movie.userservice.service.UserProfileService;
import com.movie.userservice.util.JwtUserContext;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.EnumMap;
import java.util.Map;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class UserProfileServiceImpl implements UserProfileService {

    /** Trang hiển thị lý do khoá + gửi khiếu nại (FE). */
    private static final String LOCKED_PAGE_LINK = "/tai-khoan-bi-khoa";

    private final UserProfileRepository userProfileRepository;
    private final UserProfileMapper userProfileMapper;
    private final NotificationService notificationService;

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
        userProfile.setRole(resolveInitialRole(request.getRole()));

        UserProfile savedProfile = userProfileRepository.save(userProfile);
        return userProfileMapper.toResponse(savedProfile);
    }

    /** Ưu tiên role từ request (Kafka); nếu không có thì suy ra từ JWT (luồng /me); mặc định USER. */
    private UserRole resolveInitialRole(UserRole requestedRole) {
        if (requestedRole != null) {
            return requestedRole;
        }
        var roles = JwtUserContext.getCurrentRoles();
        return roles.isEmpty() ? UserRole.USER : JwtUserContext.highestRole(roles);
    }

    @Override
    @Transactional
    public void syncStatusFromIdentity(UUID accountId, UserStatus status) {
        userProfileRepository.findByAccountId(accountId).ifPresent(profile -> {
            profile.setStatus(status);
            userProfileRepository.save(profile);
        });
    }

    @Override
    @Transactional
    public void refreshRoleIfChanged(UUID accountId, UserRole roleFromJwt) {
        if (roleFromJwt == null) {
            return;
        }
        userProfileRepository.findByAccountId(accountId).ifPresent(profile -> {
            if (profile.getRole() != roleFromJwt) {
                profile.setRole(roleFromJwt);
                userProfileRepository.save(profile);
            }
        });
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
        UserProfile target = userProfileRepository.findByAccountId(accountId)
                .orElseThrow(() -> new AppException(ErrorCode.USER_NOT_FOUND));

        boolean callerIsSuperAdmin = JwtUserContext.isSuperAdmin();
        UserRole targetRole = target.getRole() == null ? UserRole.USER : target.getRole();

        // Admin thường không được thay đổi trạng thái tài khoản ADMIN/SUPER_ADMIN.
        if (!callerIsSuperAdmin && targetRole != UserRole.USER) {
            throw new AppException(ErrorCode.CANNOT_MODIFY_ADMIN);
        }

        UserStatus newStatus = request.getStatus();
        String reason = request.getReason() == null ? null : request.getReason().trim();
        if (newStatus != UserStatus.ACTIVE && (reason == null || reason.isEmpty())) {
            throw new AppException(ErrorCode.STATUS_REASON_REQUIRED);
        }

        target.setStatus(newStatus);
        target.setStatusChangedBy(JwtUserContext.getCurrentAccountIdOrNull());
        target.setStatusChangedAt(LocalDateTime.now());
        target.setStatusReason(newStatus == UserStatus.ACTIVE ? null : reason);

        UserProfile updatedProfile = userProfileRepository.save(target);
        notifyStatusChange(updatedProfile, newStatus, reason);
        return userProfileMapper.toResponse(updatedProfile);
    }

    /** Gửi thông báo cho user khi trạng thái tài khoản thay đổi (không chặn luồng chính nếu lỗi). */
    private void notifyStatusChange(UserProfile profile, UserStatus status, String reason) {
        try {
            String title;
            String message;
            switch (status) {
                case ACTIVE -> {
                    title = "Tài khoản đã được mở khoá";
                    message = "Tài khoản của bạn đã hoạt động trở lại bình thường.";
                }
                case INACTIVE -> {
                    title = "Tài khoản bị ngừng hoạt động";
                    message = "Lý do: " + reason;
                }
                case BANNED -> {
                    title = "Tài khoản bị khoá";
                    message = "Lý do: " + reason;
                }
                case DISABLED -> {
                    title = "Tài khoản bị vô hiệu hoá";
                    message = "Lý do: " + reason;
                }
                default -> {
                    title = "Cập nhật trạng thái tài khoản";
                    message = reason == null ? "" : reason;
                }
            }
            notificationService.create(profile.getAccountId(), NotificationType.ACCOUNT, title, message, LOCKED_PAGE_LINK);
        } catch (Exception e) {
            log.warn("Không gửi được thông báo đổi trạng thái cho account {}: {}", profile.getAccountId(), e.getMessage());
        }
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
        // Cố tình KHÔNG đổi status ở đây: trạng thái chỉ được quản lý qua updateStatus()
        // (có kiểm tra role + bắt buộc lý do) và luồng khiếu nại, để tránh bỏ qua phân quyền.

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
        // Admin thường không được nhìn thấy tài khoản SUPER_ADMIN; super admin thấy tất cả.
        UserRole excludeRole = JwtUserContext.isSuperAdmin() ? null : UserRole.SUPER_ADMIN;
        return userProfileRepository.findForAdmin(normalizedKeyword, status, excludeRole, pageable)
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
                .disabled(countsByStatus.getOrDefault(UserStatus.DISABLED, 0L))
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
