package com.movie.userservice.service;

import com.movie.userservice.dto.request.DeviceRegisterRequest;
import com.movie.userservice.dto.response.UserDeviceResponse;
import com.movie.userservice.entity.UserDevice;
import com.movie.userservice.enums.NotificationType;
import com.movie.userservice.exception.AppException;
import com.movie.userservice.exception.ErrorCode;
import com.movie.userservice.repository.UserDeviceRepository;
import com.movie.userservice.util.JwtUserContext;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Manages devices signed in to an account and enforces the concurrent-device
 * limit (default 3). A device registers itself right after sign-in and
 * heartbeats while in use; the user can revoke devices remotely, which forces
 * that device to sign out on its next status check.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class UserDeviceService {

    private final UserDeviceRepository deviceRepository;
    private final NotificationService notificationService;

    @Value("${app.devices.max-per-account:3}")
    private int maxDevicesPerAccount;

    /**
     * Register (or refresh) the calling device. Throws DEVICE_LIMIT_REACHED
     * when the account already has the maximum number of active devices and
     * this device is not one of them.
     */
    @Transactional
    public UserDeviceResponse register(DeviceRegisterRequest request, String userAgent, String ipAddress) {
        UUID accountId = JwtUserContext.getCurrentAccountId();

        Optional<UserDevice> existing = deviceRepository.findByAccountIdAndDeviceId(accountId, request.deviceId());
        if (existing.isPresent()) {
            UserDevice device = existing.get();
            if (device.isRevoked()) {
                // Remote logout must win over a page reload of the old session,
                // but a genuinely fresh sign-in on this device is allowed again.
                // Distinguish them by comparing the JWT auth_time (Keycloak login
                // moment) with the revocation moment.
                if (!isFreshLoginAfter(device.getRevokedAt())) {
                    throw new AppException(ErrorCode.DEVICE_REVOKED);
                }
                ensureCapacity(accountId);
                device.setRevoked(false);
                device.setRevokedAt(null);
                notifyNewDevice(accountId, request.deviceName());
            }
            device.setDeviceName(request.deviceName());
            device.setUserAgent(userAgent);
            device.setIpAddress(ipAddress);
            device.setLastActiveAt(LocalDateTime.now());
            return toResponse(deviceRepository.save(device), request.deviceId());
        }

        ensureCapacity(accountId);

        UserDevice device = UserDevice.builder()
                .accountId(accountId)
                .deviceId(request.deviceId())
                .deviceName(request.deviceName())
                .userAgent(userAgent)
                .ipAddress(ipAddress)
                .lastActiveAt(LocalDateTime.now())
                .build();
        UserDevice saved = deviceRepository.save(device);
        log.info("Registered new device {} for account {}", request.deviceId(), accountId);
        notifyNewDevice(accountId, request.deviceName());
        return toResponse(saved, request.deviceId());
    }

    /** Heartbeat + revocation check. Returns false when this device has been revoked. */
    @Transactional
    public boolean touch(String deviceId) {
        UUID accountId = JwtUserContext.getCurrentAccountId();
        Optional<UserDevice> deviceOpt = deviceRepository.findByAccountIdAndDeviceId(accountId, deviceId);
        if (deviceOpt.isEmpty()) {
            // Unknown device (e.g. cleared server data) — treat as needing re-registration.
            return false;
        }
        UserDevice device = deviceOpt.get();
        if (device.isRevoked()) {
            return false;
        }
        device.setLastActiveAt(LocalDateTime.now());
        deviceRepository.save(device);
        return true;
    }

    @Transactional(readOnly = true)
    public List<UserDeviceResponse> list(String currentDeviceId) {
        UUID accountId = JwtUserContext.getCurrentAccountId();
        return deviceRepository.findAllByAccountIdAndRevokedFalseOrderByLastActiveAtDesc(accountId).stream()
                .map(device -> toResponse(device, currentDeviceId))
                .toList();
    }

    /** Revoke a device by its DB id. The revoked device signs out on its next heartbeat. */
    @Transactional
    public void revoke(UUID id) {
        UUID accountId = JwtUserContext.getCurrentAccountId();
        UserDevice device = deviceRepository.findById(id)
                .filter(d -> d.getAccountId().equals(accountId))
                .orElseThrow(() -> new AppException(ErrorCode.DEVICE_NOT_FOUND));
        device.setRevoked(true);
        device.setRevokedAt(LocalDateTime.now());
        deviceRepository.save(device);
        log.info("Account {} revoked device {}", accountId, device.getDeviceId());
    }

    /** Remove the calling device's registration (normal sign-out). */
    @Transactional
    public void unregister(String deviceId) {
        UUID accountId = JwtUserContext.getCurrentAccountId();
        deviceRepository.findByAccountIdAndDeviceId(accountId, deviceId)
                .ifPresent(deviceRepository::delete);
    }

    /**
     * True when the current JWT belongs to a login session started after the
     * given moment. Keycloak keeps auth_time constant across token refreshes,
     * so a revoked device's old session stays blocked while a brand-new
     * sign-in on the same device is allowed again.
     */
    private boolean isFreshLoginAfter(LocalDateTime revokedAt) {
        if (revokedAt == null) {
            return true;
        }
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (!(authentication instanceof JwtAuthenticationToken jwtAuth)) {
            return false;
        }
        Jwt jwt = jwtAuth.getToken();
        Instant authTime = null;
        Object claim = jwt.getClaim("auth_time");
        if (claim instanceof Instant instant) {
            authTime = instant;
        } else if (claim instanceof Number seconds) {
            authTime = Instant.ofEpochSecond(seconds.longValue());
        }
        if (authTime == null) {
            authTime = jwt.getIssuedAt();
        }
        if (authTime == null) {
            return false;
        }
        LocalDateTime loginAt = LocalDateTime.ofInstant(authTime, ZoneId.systemDefault());
        return loginAt.isAfter(revokedAt);
    }

    private void ensureCapacity(UUID accountId) {
        long activeDevices = deviceRepository.countByAccountIdAndRevokedFalse(accountId);
        if (activeDevices >= maxDevicesPerAccount) {
            throw new AppException(ErrorCode.DEVICE_LIMIT_REACHED,
                    "Tài khoản chỉ được đăng nhập tối đa " + maxDevicesPerAccount
                            + " thiết bị. Vui lòng đăng xuất bớt thiết bị trong phần Quản lý thiết bị.");
        }
    }

    private void notifyNewDevice(UUID accountId, String deviceName) {
        notificationService.create(accountId, NotificationType.SYSTEM,
                "Đăng nhập trên thiết bị mới",
                "Tài khoản của bạn vừa đăng nhập trên " + (deviceName == null || deviceName.isBlank() ? "một thiết bị mới" : deviceName)
                        + ". Nếu không phải bạn, hãy kiểm tra phần Quản lý thiết bị.",
                "/tai-khoan?tab=devices");
    }

    private UserDeviceResponse toResponse(UserDevice device, String currentDeviceId) {
        return new UserDeviceResponse(
                device.getId(),
                device.getDeviceId(),
                device.getDeviceName(),
                device.getUserAgent(),
                device.getIpAddress(),
                device.getDeviceId().equals(currentDeviceId),
                device.getLastActiveAt(),
                device.getCreatedAt());
    }
}
