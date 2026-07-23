package com.movie.userservice.service.impl;

import com.movie.userservice.client.IdentitySessionClient;
import com.movie.userservice.dto.response.AdminDeviceActionResponse;
import com.movie.userservice.dto.response.AdminDeviceListResponse;
import com.movie.userservice.dto.response.AdminDeviceSummaryResponse;
import com.movie.userservice.dto.response.UserDeviceResponse;
import com.movie.userservice.entity.UserDevice;
import com.movie.userservice.exception.AppException;
import com.movie.userservice.exception.ErrorCode;
import com.movie.userservice.repository.UserDeviceRepository;
import com.movie.userservice.repository.UserProfileRepository;
import com.movie.userservice.service.AdminDeviceService;
import com.movie.userservice.service.AuditService;
import com.movie.userservice.service.UserDeviceService;
import com.movie.userservice.util.JwtUserContext;
import com.movie.userservice.util.DeviceClassifier;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class AdminDeviceServiceImpl implements AdminDeviceService {

    private final UserDeviceRepository deviceRepository;
    private final UserProfileRepository userProfileRepository;
    private final UserDeviceService userDeviceService;
    private final IdentitySessionClient identitySessionClient;
    private final AuditService auditService;

    @Override
    @Transactional(readOnly = true)
    public AdminDeviceListResponse list(UUID accountId) {
        requireAccount(accountId);
        List<UserDeviceResponse> activeDevices = deviceRepository
                .findAllByAccountIdAndRevokedFalseOrderByLastActiveAtDesc(accountId).stream()
                .map(this::toResponse)
                .toList();
        List<UserDeviceResponse> recentSessions = deviceRepository
                .findAllByAccountIdOrderByLastActiveAtDesc(accountId).stream()
                .limit(20)
                .map(this::toResponse)
                .toList();
        return new AdminDeviceListResponse(
                accountId,
                activeDevices,
                recentSessions,
                userDeviceService.resolveMaxDevices(accountId),
                activeDevices.size(),
                userDeviceService.resolvePlanTier(accountId));
    }

    @Override
    @Transactional(readOnly = true)
    public List<AdminDeviceSummaryResponse> summaries(List<UUID> accountIds) {
        return accountIds.stream()
                .distinct()
                .limit(100)
                .map(accountId -> new AdminDeviceSummaryResponse(
                        accountId,
                        deviceRepository.countByAccountIdAndRevokedFalse(accountId),
                        userDeviceService.resolveMaxDevices(accountId),
                        userDeviceService.resolvePlanTier(accountId)))
                .toList();
    }

    @Override
    @Transactional
    public AdminDeviceActionResponse revoke(UUID accountId, UUID deviceRecordId, String reason) {
        userProfileRepository.lockByAccountId(accountId)
                .orElseThrow(() -> new AppException(ErrorCode.USER_NOT_FOUND));
        UserDevice device = deviceRepository.findById(deviceRecordId)
                .filter(item -> item.getAccountId().equals(accountId))
                .orElseThrow(() -> new AppException(ErrorCode.DEVICE_NOT_FOUND));
        if (device.isRevoked()) {
            return new AdminDeviceActionResponse(0, true);
        }

        device.setRevoked(true);
        device.setRevokedAt(LocalDateTime.now());
        deviceRepository.save(device);
        boolean identitySynced = identitySessionClient.revokeSession(device.getAuthSessionId());
        audit("ADMIN_DEVICE_REVOKE", accountId, device,
                "reason=" + cleanReason(reason) + "; identitySync=" + identitySynced);
        log.info("Admin revoked device {} for account {}", deviceRecordId, accountId);
        return new AdminDeviceActionResponse(1, identitySynced);
    }

    @Override
    @Transactional
    public AdminDeviceActionResponse revokeAll(UUID accountId, String reason) {
        userProfileRepository.lockByAccountId(accountId)
                .orElseThrow(() -> new AppException(ErrorCode.USER_NOT_FOUND));
        List<UserDevice> activeDevices = deviceRepository
                .findAllByAccountIdAndRevokedFalseOrderByLastActiveAtDesc(accountId);
        LocalDateTime now = LocalDateTime.now();
        activeDevices.forEach(device -> {
            device.setRevoked(true);
            device.setRevokedAt(now);
        });
        deviceRepository.saveAll(activeDevices);
        boolean identitySynced = identitySessionClient.logoutUser(accountId);
        auditService.log(
                JwtUserContext.getCurrentAccountIdOrNull(),
                "ADMIN_DEVICE_REVOKE_ALL",
                "UserDevice",
                accountId.toString(),
                "revokedCount=" + activeDevices.size() + "; reason=" + cleanReason(reason)
                        + "; identitySync=" + identitySynced);
        log.info("Admin revoked {} devices for account {}", activeDevices.size(), accountId);
        return new AdminDeviceActionResponse(activeDevices.size(), identitySynced);
    }

    private void requireAccount(UUID accountId) {
        if (!userProfileRepository.existsByAccountId(accountId)) {
            throw new AppException(ErrorCode.USER_NOT_FOUND);
        }
    }

    private void audit(String action, UUID accountId, UserDevice device, String detail) {
        auditService.log(
                JwtUserContext.getCurrentAccountIdOrNull(),
                action,
                "UserDevice",
                device.getId().toString(),
                "accountId=" + accountId + "; device=" + device.getDeviceName() + "; " + detail);
    }

    private String cleanReason(String reason) {
        return reason == null ? "" : reason.trim().replaceAll("[\\r\\n]+", " ");
    }

    private UserDeviceResponse toResponse(UserDevice device) {
        var type = device.getDeviceType();
        var platform = device.getPlatform();
        var browser = device.getBrowser();
        if (type == null || platform == null) {
            var classified = DeviceClassifier.classify(device.getUserAgent());
            if (type == null) {
                type = classified.deviceType();
            }
            if (platform == null) {
                platform = classified.platform();
            }
            if (browser == null || browser.isBlank()) {
                browser = classified.browser();
            }
        }
        return new UserDeviceResponse(
                device.getId(),
                device.getDeviceId(),
                device.getDeviceName(),
                type,
                platform,
                browser,
                device.getUserAgent(),
                device.getIpAddress(),
                false,
                device.isRevoked(),
                device.getRevokedAt(),
                device.getLastActiveAt(),
                device.getCreatedAt());
    }
}
