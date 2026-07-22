package com.movie.userservice.service;

import com.movie.userservice.client.IdentitySessionClient;
import com.movie.userservice.entity.UserDevice;
import com.movie.userservice.entity.UserProfile;
import com.movie.userservice.repository.UserDeviceRepository;
import com.movie.userservice.repository.UserProfileRepository;
import com.movie.userservice.service.impl.AdminDeviceServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AdminDeviceServiceTest {

    @Mock
    private UserDeviceRepository deviceRepository;
    @Mock
    private UserProfileRepository userProfileRepository;
    @Mock
    private UserDeviceService userDeviceService;
    @Mock
    private IdentitySessionClient identitySessionClient;
    @Mock
    private AuditService auditService;

    private AdminDeviceService service;
    private UUID accountId;

    @BeforeEach
    void setUp() {
        service = new AdminDeviceServiceImpl(
                deviceRepository,
                userProfileRepository,
                userDeviceService,
                identitySessionClient,
                auditService);
        accountId = UUID.randomUUID();
    }

    @Test
    void listReturnsQuotaActiveDevicesAndRecentHistory() {
        UserDevice active = device("active", false);
        UserDevice signedOut = device("signed-out", true);
        when(userProfileRepository.existsByAccountId(accountId)).thenReturn(true);
        when(deviceRepository.findAllByAccountIdAndRevokedFalseOrderByLastActiveAtDesc(accountId))
                .thenReturn(List.of(active));
        when(deviceRepository.findAllByAccountIdOrderByLastActiveAtDesc(accountId))
                .thenReturn(List.of(active, signedOut));
        when(userDeviceService.resolveMaxDevices(accountId)).thenReturn(3);
        when(userDeviceService.resolvePlanTier(accountId)).thenReturn("VIP");

        var result = service.list(accountId);

        assertEquals(1, result.activeCount());
        assertEquals(3, result.maxDevices());
        assertEquals("VIP", result.planTier());
        assertEquals(2, result.recentSessions().size());
        assertTrue(result.recentSessions().get(1).revoked());
    }

    @Test
    void revokeOneUpdatesApplicationStateAndIdentitySession() {
        UserDevice device = device("laptop", false);
        device.setAuthSessionId("keycloak-session");
        when(userProfileRepository.lockByAccountId(accountId))
                .thenReturn(Optional.of(UserProfile.builder().accountId(accountId).build()));
        when(deviceRepository.findById(device.getId())).thenReturn(Optional.of(device));
        when(identitySessionClient.revokeSession("keycloak-session")).thenReturn(true);

        var result = service.revoke(accountId, device.getId(), "Thiết bị lạ");

        assertTrue(device.isRevoked());
        assertEquals(1, result.revokedCount());
        assertTrue(result.identitySyncSucceeded());
        verify(deviceRepository).save(device);
        verify(identitySessionClient).revokeSession("keycloak-session");
    }

    @Test
    void revokeAllStillBlocksApplicationDevicesWhenIdentitySyncFails() {
        UserDevice laptop = device("laptop", false);
        UserDevice television = device("television", false);
        when(userProfileRepository.lockByAccountId(accountId))
                .thenReturn(Optional.of(UserProfile.builder().accountId(accountId).build()));
        when(deviceRepository.findAllByAccountIdAndRevokedFalseOrderByLastActiveAtDesc(accountId))
                .thenReturn(List.of(laptop, television));
        when(identitySessionClient.logoutUser(accountId)).thenReturn(false);

        var result = service.revokeAll(accountId, "Support xử lý tài khoản bị lộ");

        assertTrue(laptop.isRevoked());
        assertTrue(television.isRevoked());
        assertEquals(2, result.revokedCount());
        assertFalse(result.identitySyncSucceeded());
        verify(deviceRepository).saveAll(List.of(laptop, television));
    }

    private UserDevice device(String name, boolean revoked) {
        LocalDateTime now = LocalDateTime.now();
        return UserDevice.builder()
                .id(UUID.randomUUID())
                .accountId(accountId)
                .deviceId(name)
                .deviceName(name)
                .revoked(revoked)
                .revokedAt(revoked ? now : null)
                .lastActiveAt(now)
                .createdAt(now.minusDays(1))
                .build();
    }
}
