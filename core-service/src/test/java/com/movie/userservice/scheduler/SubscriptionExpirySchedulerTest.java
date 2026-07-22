package com.movie.userservice.scheduler;

import com.movie.userservice.entity.SubscriptionPlan;
import com.movie.userservice.entity.UserProfile;
import com.movie.userservice.entity.UserSubscription;
import com.movie.userservice.enums.NotificationType;
import com.movie.userservice.enums.SubscriptionStatus;
import com.movie.userservice.repository.UserProfileRepository;
import com.movie.userservice.repository.UserSubscriptionRepository;
import com.movie.userservice.service.EmailService;
import com.movie.userservice.service.NotificationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SubscriptionExpirySchedulerTest {

    @Mock
    private UserSubscriptionRepository userSubscriptionRepository;

    @Mock
    private UserProfileRepository userProfileRepository;

    @Mock
    private NotificationService notificationService;

    @Mock
    private EmailService emailService;

    @InjectMocks
    private SubscriptionExpiryScheduler scheduler;

    private UUID userId;
    private UserSubscription expiringSub;
    private UserProfile userProfile;

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(scheduler, "expiringSoonDays", 3);
        userId = UUID.randomUUID();

        SubscriptionPlan plan = SubscriptionPlan.builder()
                .id(UUID.randomUUID())
                .name("Gói Premium 1 Tháng")
                .slug("premium-1-month")
                .build();

        expiringSub = UserSubscription.builder()
                .id(UUID.randomUUID())
                .userId(userId)
                .plan(plan)
                .status(SubscriptionStatus.ACTIVE)
                .startDate(LocalDateTime.now().minusDays(27))
                .endDate(LocalDateTime.now().plusDays(3))
                .autoRenew(true)
                .build();

        userProfile = UserProfile.builder()
                .id(UUID.randomUUID())
                .accountId(userId)
                .email("user@example.com")
                .fullName("Nguyễn Văn A")
                .build();
    }

    @Test
    void expireOverdueSubscriptionsSendsInAppAndEmailNotifications() {
        when(userSubscriptionRepository.findExpiredSubscriptions(eq(SubscriptionStatus.ACTIVE), any()))
                .thenReturn(List.of());
        when(userSubscriptionRepository.expireOverdueSubscriptions(any())).thenReturn(0);
        when(userSubscriptionRepository.findExpiringSoonNotNotified(any(), any()))
                .thenReturn(List.of(expiringSub));
        when(userProfileRepository.findByAccountId(userId))
                .thenReturn(Optional.of(userProfile));

        scheduler.expireOverdueSubscriptions();

        verify(notificationService).create(
                eq(userId),
                eq(NotificationType.SUBSCRIPTION),
                eq("Gói VIP sắp hết hạn"),
                any(),
                eq("/tai-khoan?tab=billing"));

        verify(emailService).sendSubscriptionExpiringEmail(
                eq("user@example.com"),
                eq("Nguyễn Văn A"),
                eq("Gói Premium 1 Tháng"),
                eq(expiringSub.getEndDate().toLocalDate()),
                any(Long.class));

        verify(userSubscriptionRepository).save(expiringSub);
    }
}
