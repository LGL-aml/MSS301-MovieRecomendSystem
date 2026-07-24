package com.movie.userservice.service.impl;

import com.movie.userservice.constant.PlanFeatureCodes;
import com.movie.userservice.dto.request.DeviceRegisterRequest;
import com.movie.userservice.dto.response.DeviceListResponse;
import com.movie.userservice.dto.response.UserDeviceResponse;
import com.movie.userservice.entity.SubscriptionPlan;
import com.movie.userservice.entity.UserDevice;
import com.movie.userservice.entity.UserSubscription;
import com.movie.userservice.enums.NotificationType;
import com.movie.userservice.enums.PlanTier;
import com.movie.userservice.exception.AppException;
import com.movie.userservice.exception.ErrorCode;
import com.movie.userservice.repository.SubscriptionPlanFeatureRepository;
import com.movie.userservice.repository.UserDeviceRepository;
import com.movie.userservice.repository.UserProfileRepository;
import com.movie.userservice.repository.UserSubscriptionRepository;
import com.movie.userservice.service.NotificationService;
import com.movie.userservice.service.UserDeviceService;
import com.movie.userservice.util.DeviceClassifier;
import com.movie.userservice.util.JwtUserContext;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

/**
 * Manages devices signed in to an account and enforces concurrent-device limits
 * by subscription tier:
 * <ul>
 *   <li>Free (no active plan) → 1 device</li>
 *   <li>VIP → 3 devices</li>
 *   <li>Premium → 5 devices</li>
 * </ul>
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class UserDeviceServiceImpl implements UserDeviceService {

    static final int FREE_MAX_DEVICES = 1;
    static final int VIP_MAX_DEVICES = 3;
    static final int PREMIUM_MAX_DEVICES = 5;

    private final UserDeviceRepository deviceRepository;
    private final UserProfileRepository userProfileRepository;
    private final UserSubscriptionRepository subscriptionRepository;
    private final SubscriptionPlanFeatureRepository planFeatureRepository;
    private final NotificationService notificationService;

    /**
     * Register (or refresh) the calling device. Throws DEVICE_LIMIT_REACHED
     * when the account already has the maximum number of active devices and
     * this device is not one of them.
     */
    @Override
    @Transactional
    public UserDeviceResponse register(DeviceRegisterRequest request, String userAgent, String ipAddress) {
        UUID accountId = JwtUserContext.getCurrentAccountId();
        // Serialize registrations for the account so two new browsers cannot both
        // observe the last free quota slot and exceed the plan limit.
        userProfileRepository.lockByAccountId(accountId);

        Optional<UserDevice> existing = deviceRepository.findByAccountIdAndDeviceId(accountId, request.deviceId());
        if (existing.isPresent()) {
            UserDevice device = existing.get();
            if (device.isRevoked()) {
                // Remote logout must win over a page reload of the old session,
                // but a genuinely fresh sign-in on this device is allowed again.
                // Distinguish them by comparing the JWT auth_time (Keycloak login
                // moment) with the revocation moment.
                if (!isNewLoginSession(device)) {
                    throw new AppException(ErrorCode.DEVICE_REVOKED);
                }
                ensureCapacity(accountId);
                device.setRevoked(false);
                device.setRevokedAt(null);
                notifyNewDevice(accountId, request.deviceName());
            }
            applyClassification(device, request, userAgent, ipAddress);
            return toResponse(deviceRepository.save(device), request.deviceId());
        }

        ensureCapacity(accountId);

        UserDevice device = UserDevice.builder()
                .accountId(accountId)
                .deviceId(request.deviceId())
                .authSessionId(currentAuthSessionId())
                .lastActiveAt(LocalDateTime.now())
                .build();
        applyClassification(device, request, userAgent, ipAddress);
        UserDevice saved = deviceRepository.save(device);
        log.info("Registered new device {} ({}/{}) for account {}",
                request.deviceId(), saved.getDeviceType(), saved.getPlatform(), accountId);
        notifyNewDevice(accountId, saved.getDeviceName());
        return toResponse(saved, request.deviceId());
    }

    /**
     * Explicitly move one device slot to the calling browser. IP address is audit
     * metadata only; identity and quota are always based on accountId + deviceId.
     * When the account is full, the least-recently-active other device is revoked
     * atomically before this device is activated.
     */
    @Override
    @Transactional
    public UserDeviceResponse replaceOldest(DeviceRegisterRequest request, String userAgent, String ipAddress) {
        UUID accountId = JwtUserContext.getCurrentAccountId();
        userProfileRepository.lockByAccountId(accountId);

        Optional<UserDevice> currentOpt = deviceRepository
                .findByAccountIdAndDeviceId(accountId, request.deviceId());
        if (currentOpt.isPresent() && !currentOpt.get().isRevoked()) {
            return refreshDevice(currentOpt.get(), request, userAgent, ipAddress);
        }
        if (currentOpt.isPresent() && !isNewLoginSession(currentOpt.get())) {
            throw new AppException(ErrorCode.DEVICE_REVOKED);
        }

        List<UserDevice> activeDevices = deviceRepository
                .findAllByAccountIdAndRevokedFalseOrderByLastActiveAtDesc(accountId);
        int maxDevices = resolveMaxDevices(accountId);
        int revokeCount = Math.max(0, activeDevices.size() - maxDevices + 1);
        LocalDateTime now = LocalDateTime.now();

        activeDevices.stream()
                .filter(device -> !device.getDeviceId().equals(request.deviceId()))
                .sorted(Comparator.comparing(
                        UserDevice::getLastActiveAt,
                        Comparator.nullsFirst(Comparator.naturalOrder())))
                .limit(revokeCount)
                .forEach(device -> {
                    device.setRevoked(true);
                    device.setRevokedAt(now);
                    deviceRepository.save(device);
                    log.info("Account {} replaced device {} with {}",
                            accountId, device.getDeviceId(), request.deviceId());
                });

        UserDevice current = currentOpt.orElseGet(() -> UserDevice.builder()
                .accountId(accountId)
                .deviceId(request.deviceId())
                .build());
        current.setRevoked(false);
        current.setRevokedAt(null);
        UserDeviceResponse response = refreshDevice(current, request, userAgent, ipAddress);
        notifyNewDevice(accountId, request.deviceName());
        return response;
    }

    /** Heartbeat + revocation check. Returns false when this device has been revoked. */
    @Override
    @Transactional
    public boolean touch(String deviceId) {
        UUID accountId = JwtUserContext.getCurrentAccountId();
        Optional<UserDevice> deviceOpt = deviceRepository.findByAccountIdAndDeviceId(accountId, deviceId);
        if (deviceOpt.isEmpty()) {
            // Unknown device (e.g. cleared server data) — treat as needing re-registration.
            return false;
        }
        UserDevice device = deviceOpt.get();
        if (device.isRevoked() || !isCurrentLoginSession(device)) {
            return false;
        }
        device.setLastActiveAt(LocalDateTime.now());
        deviceRepository.save(device);
        return true;
    }

    /** Enforce device registration at the protected resource boundary. */
    @Override
    @Transactional
    public void assertActiveDevice(String deviceId) {
        if (deviceId == null || deviceId.isBlank()) {
            throw new AppException(ErrorCode.DEVICE_REGISTRATION_REQUIRED);
        }
        UUID accountId = JwtUserContext.getCurrentAccountId();
        UserDevice device = deviceRepository.findByAccountIdAndDeviceId(accountId, deviceId)
                .orElseThrow(() -> new AppException(ErrorCode.DEVICE_REGISTRATION_REQUIRED));
        if (device.isRevoked() || !isCurrentLoginSession(device)) {
            throw new AppException(ErrorCode.DEVICE_REVOKED);
        }
        device.setLastActiveAt(LocalDateTime.now());
        deviceRepository.save(device);
    }

    @Override
    @Transactional(readOnly = true)
    public DeviceListResponse list(String currentDeviceId) {
        UUID accountId = JwtUserContext.getCurrentAccountId();
        List<UserDeviceResponse> devices = deviceRepository
                .findAllByAccountIdAndRevokedFalseOrderByLastActiveAtDesc(accountId).stream()
                .map(device -> toResponse(device, currentDeviceId))
                .toList();
        List<UserDeviceResponse> recentSessions = deviceRepository
                .findAllByAccountIdOrderByLastActiveAtDesc(accountId).stream()
                .limit(20)
                .map(device -> toResponse(device, currentDeviceId))
                .toList();
        int maxDevices = resolveMaxDevices(accountId);
        String planTier = resolvePlanTier(accountId);
        return new DeviceListResponse(devices, recentSessions, maxDevices, devices.size(), planTier);
    }

    /** Revoke a device by its DB id. The revoked device signs out on its next heartbeat. */
    @Override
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

    /** Revoke all active sessions except the browser issuing the request. */
    @Override
    @Transactional
    public long revokeOthers(String currentDeviceId) {
        UUID accountId = JwtUserContext.getCurrentAccountId();
        userProfileRepository.lockByAccountId(accountId);
        LocalDateTime now = LocalDateTime.now();
        List<UserDevice> otherDevices = deviceRepository
                .findAllByAccountIdAndRevokedFalseOrderByLastActiveAtDesc(accountId).stream()
                .filter(device -> !device.getDeviceId().equals(currentDeviceId))
                .toList();
        otherDevices.forEach(device -> {
            device.setRevoked(true);
            device.setRevokedAt(now);
        });
        deviceRepository.saveAll(otherDevices);
        log.info("Account {} revoked {} other devices", accountId, otherDevices.size());
        return otherDevices.size();
    }

    /** Sign out the calling device while retaining its security history. */
    @Override
    @Transactional
    public void unregister(String deviceId) {
        UUID accountId = JwtUserContext.getCurrentAccountId();
        deviceRepository.findByAccountIdAndDeviceId(accountId, deviceId)
                .ifPresent(device -> {
                    device.setRevoked(true);
                    device.setRevokedAt(LocalDateTime.now());
                    deviceRepository.save(device);
                });
    }

    /**
     * True when the current JWT belongs to a login session started after the
     * given moment. Keycloak keeps auth_time constant across token refreshes,
     * so a revoked device's old session stays blocked while a brand-new
     * sign-in on the same device is allowed again.
     */
    private boolean isNewLoginSession(UserDevice device) {
        String currentSessionId = currentAuthSessionId();
        if (currentSessionId != null && device.getAuthSessionId() != null) {
            return !currentSessionId.equals(device.getAuthSessionId());
        }
        return isFreshLoginAfter(device.getRevokedAt());
    }

    private boolean isCurrentLoginSession(UserDevice device) {
        String currentSessionId = currentAuthSessionId();
        return currentSessionId == null
                || device.getAuthSessionId() == null
                || currentSessionId.equals(device.getAuthSessionId());
    }

    private String currentAuthSessionId() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (!(authentication instanceof JwtAuthenticationToken jwtAuth)) {
            return null;
        }
        Jwt jwt = jwtAuth.getToken();
        String sessionId = jwt.getClaimAsString("sid");
        if (sessionId == null || sessionId.isBlank()) {
            sessionId = jwt.getClaimAsString("session_state");
        }
        return sessionId == null || sessionId.isBlank() ? null : sessionId;
    }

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
        int maxDevices = resolveMaxDevices(accountId);
        long activeDevices = deviceRepository.countByAccountIdAndRevokedFalse(accountId);
        if (activeDevices >= maxDevices) {
            throw new AppException(ErrorCode.DEVICE_LIMIT_REACHED,
                    "Tài khoản chỉ được đăng nhập tối đa " + maxDevices
                            + " thiết bị (" + resolvePlanTier(accountId) + "). "
                            + "Vui lòng đăng xuất bớt thiết bị trong phần Quản lý thiết bị.");
        }
    }

    private UserDeviceResponse refreshDevice(
            UserDevice device,
            DeviceRegisterRequest request,
            String userAgent,
            String ipAddress) {
        applyClassification(device, request, userAgent, ipAddress);
        return toResponse(deviceRepository.save(device), request.deviceId());
    }

    /**
     * Persist UA-derived type/platform/browser. Client hints fill UNKNOWN only.
     * Prefer a non-blank client display name; otherwise use the classifier label.
     */
    private void applyClassification(
            UserDevice device,
            DeviceRegisterRequest request,
            String userAgent,
            String ipAddress) {
        DeviceClassifier.Classification classified = DeviceClassifier.classify(
                userAgent,
                request.deviceType(),
                request.platform(),
                request.browser());
        String displayName = request.deviceName() != null && !request.deviceName().isBlank()
                ? request.deviceName().trim()
                : classified.displayName();
        device.setDeviceName(displayName);
        device.setDeviceType(classified.deviceType());
        device.setPlatform(classified.platform());
        device.setBrowser(classified.browser());
        device.setUserAgent(userAgent);
        device.setIpAddress(ipAddress);
        device.setAuthSessionId(currentAuthSessionId());
        device.setLastActiveAt(LocalDateTime.now());
    }

    /**
     * Resolve max devices from plan feature MAX_DEVICES when present;
     * otherwise fall back to tier defaults (Free=1, VIP=3, Premium=5).
     */
    @Override
    public int resolveMaxDevices(UUID accountId) {
        return findActivePlan(accountId)
                .map(this::maxDevicesForPlan)
                .orElse(FREE_MAX_DEVICES);
    }

    @Override
    public String resolvePlanTier(UUID accountId) {
        return findActivePlan(accountId)
                .map(this::tierForPlan)
                .orElse("FREE");
    }

    private Optional<SubscriptionPlan> findActivePlan(UUID accountId) {
        return subscriptionRepository
                .findEffectiveSubscription(accountId, LocalDateTime.now())
                .map(UserSubscription::getPlan);
    }

    private int maxDevicesForPlan(SubscriptionPlan plan) {
        if (plan.getId() != null) {
            Optional<String> configured = planFeatureRepository
                    .findValueByPlanIdAndFeatureCode(plan.getId(), PlanFeatureCodes.MAX_DEVICES);
            if (configured.isPresent()) {
                try {
                    int value = Integer.parseInt(configured.get().trim());
                    if (value > 0) {
                        return value;
                    }
                } catch (NumberFormatException ignored) {
                    // fall through to tier defaults
                }
            }
        }
        return maxDevicesForPlanSlug(plan.getSlug());
    }

    private String tierForPlan(SubscriptionPlan plan) {
        if (plan.getTier() != null) {
            return plan.getTier().name();
        }
        return tierForPlanSlug(plan.getSlug());
    }

    static int maxDevicesForPlanSlug(String slug) {
        if (slug == null || slug.isBlank()) {
            return FREE_MAX_DEVICES;
        }
        String normalized = slug.toLowerCase(Locale.ROOT);
        if (normalized.startsWith("premium")) {
            return PREMIUM_MAX_DEVICES;
        }
        if (normalized.startsWith("vip")) {
            return VIP_MAX_DEVICES;
        }
        return FREE_MAX_DEVICES;
    }

    static String tierForPlanSlug(String slug) {
        if (slug == null || slug.isBlank()) {
            return "FREE";
        }
        String normalized = slug.toLowerCase(Locale.ROOT);
        if (normalized.startsWith("premium")) {
            return PlanTier.PREMIUM.name();
        }
        if (normalized.startsWith("vip")) {
            return PlanTier.VIP.name();
        }
        return PlanTier.FREE.name();
    }

    private void notifyNewDevice(UUID accountId, String deviceName) {
        notificationService.create(accountId, NotificationType.SYSTEM,
                "Đăng nhập trên thiết bị mới",
                "Tài khoản của bạn vừa đăng nhập trên " + (deviceName == null || deviceName.isBlank() ? "một thiết bị mới" : deviceName)
                        + ". Nếu không phải bạn, hãy kiểm tra phần Quản lý thiết bị.",
                "/tai-khoan?tab=devices");
    }

    private UserDeviceResponse toResponse(UserDevice device, String currentDeviceId) {
        var type = device.getDeviceType();
        var platform = device.getPlatform();
        var browser = device.getBrowser();
        // Backfill classification for rows created before device_type/platform columns existed.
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
                !device.isRevoked() && device.getDeviceId().equals(currentDeviceId),
                device.isRevoked(),
                device.getRevokedAt(),
                device.getLastActiveAt(),
                device.getCreatedAt());
    }
}
