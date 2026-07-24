package com.movie.userservice.service;

import com.movie.userservice.dto.request.DeviceRegisterRequest;
import com.movie.userservice.entity.UserDevice;
import com.movie.userservice.exception.AppException;
import com.movie.userservice.exception.ErrorCode;
import com.movie.userservice.repository.SubscriptionPlanFeatureRepository;
import com.movie.userservice.repository.UserDeviceRepository;
import com.movie.userservice.repository.UserProfileRepository;
import com.movie.userservice.repository.UserSubscriptionRepository;
import com.movie.userservice.service.impl.UserDeviceServiceImpl;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class UserDeviceServiceTest {

    @Mock
    private UserDeviceRepository deviceRepository;
    @Mock
    private UserProfileRepository userProfileRepository;
    @Mock
    private UserSubscriptionRepository subscriptionRepository;
    @Mock
    private SubscriptionPlanFeatureRepository planFeatureRepository;
    @Mock
    private NotificationService notificationService;

    private UserDeviceService service;
    private UUID accountId;

    @BeforeEach
    void setUp() {
        service = new UserDeviceServiceImpl(
                deviceRepository,
                userProfileRepository,
                subscriptionRepository,
                planFeatureRepository,
                notificationService);
        accountId = UUID.randomUUID();
        Jwt jwt = Jwt.withTokenValue("test-token")
                .header("alg", "none")
                .subject(accountId.toString())
                .issuedAt(Instant.now())
                .claim("auth_time", Instant.now())
                .claim("sid", "session-1")
                .build();
        SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(jwt));
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void freePlanRejectsASecondDeviceWithoutExplicitReplacement() {
        when(subscriptionRepository.findEffectiveSubscription(any(), any())).thenReturn(Optional.empty());
        when(deviceRepository.findByAccountIdAndDeviceId(accountId, "new-device"))
                .thenReturn(Optional.empty());
        when(deviceRepository.countByAccountIdAndRevokedFalse(accountId)).thenReturn(1L);

        AppException error = assertThrows(AppException.class, () -> service.register(
                new DeviceRegisterRequest("new-device", "Chrome trên Windows"),
                "user-agent",
                "203.0.113.10"));

        assertEquals(ErrorCode.DEVICE_LIMIT_REACHED, error.getErrorCode());
        verify(deviceRepository, never()).save(any());
    }

    @Test
    void explicitReplacementRevokesOldestDeviceAndActivatesCurrentBrowser() {
        when(subscriptionRepository.findEffectiveSubscription(any(), any())).thenReturn(Optional.empty());
        UserDevice oldDevice = device("old-device", LocalDateTime.now().minusHours(2));
        when(deviceRepository.findByAccountIdAndDeviceId(accountId, "new-device"))
                .thenReturn(Optional.empty());
        when(deviceRepository.findAllByAccountIdAndRevokedFalseOrderByLastActiveAtDesc(accountId))
                .thenReturn(List.of(oldDevice));
        when(deviceRepository.save(any(UserDevice.class))).thenAnswer(invocation -> invocation.getArgument(0));

        var response = service.replaceOldest(
                new DeviceRegisterRequest("new-device", "Safari trên iOS"),
                "new-user-agent",
                "198.51.100.20");

        assertTrue(oldDevice.isRevoked());
        assertTrue(response.current());
        assertEquals("new-device", response.deviceId());
        assertEquals("198.51.100.20", response.ipAddress());
    }

    @Test
    void changingIpDoesNotCreateOrConsumeAnotherDeviceSlot() {
        UserDevice sameBrowser = device("same-device", LocalDateTime.now().minusMinutes(5));
        sameBrowser.setIpAddress("192.0.2.1");
        when(deviceRepository.findByAccountIdAndDeviceId(accountId, "same-device"))
                .thenReturn(Optional.of(sameBrowser));
        when(deviceRepository.save(sameBrowser)).thenReturn(sameBrowser);

        var response = service.register(
                new DeviceRegisterRequest("same-device", "Chrome trên Windows"),
                "updated-user-agent",
                "192.0.2.99");

        assertEquals("192.0.2.99", response.ipAddress());
        verify(deviceRepository, never()).countByAccountIdAndRevokedFalse(any());
    }

    @Test
    void revokedDeviceCannotReturnWithARefreshedTokenFromTheSameLoginSession() {
        UserDevice revoked = device("revoked-device", LocalDateTime.now().minusMinutes(5));
        revoked.setRevoked(true);
        revoked.setRevokedAt(LocalDateTime.now().minusMinutes(1));
        revoked.setAuthSessionId("session-1");
        when(deviceRepository.findByAccountIdAndDeviceId(accountId, "revoked-device"))
                .thenReturn(Optional.of(revoked));

        AppException error = assertThrows(AppException.class, () -> service.register(
                new DeviceRegisterRequest("revoked-device", "Chrome trên Windows"),
                "refreshed-user-agent",
                "203.0.113.20"));

        assertEquals(ErrorCode.DEVICE_REVOKED, error.getErrorCode());
        verify(deviceRepository, never()).save(any());
    }

    @Test
    void heartbeatRejectsADeviceIdUsedByAnotherKeycloakSession() {
        UserDevice device = device("copied-device-id", LocalDateTime.now().minusMinutes(1));
        device.setAuthSessionId("different-session");
        when(deviceRepository.findByAccountIdAndDeviceId(accountId, "copied-device-id"))
                .thenReturn(Optional.of(device));

        assertFalse(service.touch("copied-device-id"));
        verify(deviceRepository, never()).save(any());
    }

    @Test
    void deviceListIncludesActiveDevicesAndRecentSignedOutHistory() {
        when(subscriptionRepository.findEffectiveSubscription(any(), any())).thenReturn(Optional.empty());
        UserDevice current = device("current-device", LocalDateTime.now());
        current.setAuthSessionId("session-1");
        UserDevice signedOut = device("old-device", LocalDateTime.now().minusDays(1));
        signedOut.setRevoked(true);
        signedOut.setRevokedAt(LocalDateTime.now().minusHours(2));
        when(deviceRepository.findAllByAccountIdAndRevokedFalseOrderByLastActiveAtDesc(accountId))
                .thenReturn(List.of(current));
        when(deviceRepository.findAllByAccountIdOrderByLastActiveAtDesc(accountId))
                .thenReturn(List.of(current, signedOut));

        var result = service.list("current-device");

        assertEquals(1, result.activeCount());
        assertEquals(2, result.recentSessions().size());
        assertTrue(result.devices().getFirst().current());
        assertTrue(result.recentSessions().get(1).revoked());
    }

    @Test
    void revokeOthersKeepsCurrentBrowserAndRevokesEveryOtherActiveDevice() {
        UserDevice current = device("current-device", LocalDateTime.now());
        UserDevice laptop = device("laptop", LocalDateTime.now().minusMinutes(5));
        UserDevice television = device("television", LocalDateTime.now().minusMinutes(10));
        when(deviceRepository.findAllByAccountIdAndRevokedFalseOrderByLastActiveAtDesc(accountId))
                .thenReturn(List.of(current, laptop, television));

        long revokedCount = service.revokeOthers("current-device");

        assertEquals(2, revokedCount);
        assertFalse(current.isRevoked());
        assertTrue(laptop.isRevoked());
        assertTrue(television.isRevoked());
        verify(deviceRepository).saveAll(List.of(laptop, television));
    }

    @Test
    void normalSignOutRetainsDeviceAsRevokedHistory() {
        UserDevice current = device("current-device", LocalDateTime.now());
        when(deviceRepository.findByAccountIdAndDeviceId(accountId, "current-device"))
                .thenReturn(Optional.of(current));

        service.unregister("current-device");

        assertTrue(current.isRevoked());
        assertTrue(current.getRevokedAt() != null);
        verify(deviceRepository).save(current);
        verify(deviceRepository, never()).delete(any());
    }

    private UserDevice device(String deviceId, LocalDateTime lastActiveAt) {
        return UserDevice.builder()
                .id(UUID.randomUUID())
                .accountId(accountId)
                .deviceId(deviceId)
                .deviceName(deviceId)
                .lastActiveAt(lastActiveAt)
                .createdAt(lastActiveAt.minusDays(1))
                .build();
    }
}
