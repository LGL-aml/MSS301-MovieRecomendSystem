package com.movie.userservice.scheduler;

import com.movie.userservice.entity.UserProfile;
import com.movie.userservice.entity.UserSubscription;
import com.movie.userservice.enums.NotificationType;
import com.movie.userservice.enums.SubscriptionStatus;
import com.movie.userservice.repository.UserProfileRepository;
import com.movie.userservice.repository.UserSubscriptionRepository;
import com.movie.userservice.service.EmailService;
import com.movie.userservice.service.NotificationService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;

/**
 * Scheduled job that expires overdue subscriptions and notifies users about
 * subscriptions that just expired or are about to expire via In-App Notification and Email.
 * Runs daily at 2:00 AM (configurable via app.subscription.expiry-check-cron).
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class SubscriptionExpiryScheduler {

    private final UserSubscriptionRepository userSubscriptionRepository;
    private final UserProfileRepository userProfileRepository;
    private final NotificationService notificationService;
    private final EmailService emailService;

    @Value("${app.subscription.expiring-soon-days:3}")
    private int expiringSoonDays;

    @Scheduled(cron = "${app.subscription.expiry-check-cron:0 0 2 * * *}")
    @Transactional
    public void expireOverdueSubscriptions() {
        log.info("Running subscription expiry check...");
        LocalDateTime now = LocalDateTime.now();

        // Notify users whose subscription is being expired, then bulk-expire.
        List<UserSubscription> expired = userSubscriptionRepository
                .findExpiredSubscriptions(SubscriptionStatus.ACTIVE, now);
        for (UserSubscription sub : expired) {
            notificationService.create(sub.getUserId(), NotificationType.SUBSCRIPTION,
                    "Gói VIP đã hết hạn",
                    "Gói " + sub.getPlan().getName() + " của bạn đã hết hạn ngày "
                            + sub.getEndDate().toLocalDate() + ". Gia hạn ngay để tiếp tục xem không giới hạn.",
                    "/premium");
        }

        int expiredCount = userSubscriptionRepository.expireOverdueSubscriptions(now);
        if (expiredCount > 0) {
            log.info("Expired {} overdue subscriptions", expiredCount);
        } else {
            log.debug("No overdue subscriptions found");
        }

        notifyExpiringSoon(now);
    }

    private void notifyExpiringSoon(LocalDateTime now) {
        List<UserSubscription> expiringSoon = userSubscriptionRepository
                .findExpiringSoonNotNotified(now, now.plusDays(expiringSoonDays));
        for (UserSubscription sub : expiringSoon) {
            long daysLeft = Math.max(1, ChronoUnit.DAYS.between(now, sub.getEndDate()));
            notificationService.create(sub.getUserId(), NotificationType.SUBSCRIPTION,
                    "Gói VIP sắp hết hạn",
                    "Gói " + sub.getPlan().getName() + " sẽ hết hạn sau " + daysLeft + " ngày ("
                            + sub.getEndDate().toLocalDate() + "). "
                            + (sub.isAutoRenew()
                                    ? "Gói sẽ được tự động gia hạn."
                                    : "Gia hạn sớm để không gián đoạn trải nghiệm."),
                    "/tai-khoan?tab=billing");

            // Send Email Notification to user
            Optional<UserProfile> profileOpt = userProfileRepository.findByAccountId(sub.getUserId());
            if (profileOpt.isPresent()) {
                UserProfile profile = profileOpt.get();
                emailService.sendSubscriptionExpiringEmail(
                        profile.getEmail(),
                        profile.getFullName(),
                        sub.getPlan().getName(),
                        sub.getEndDate().toLocalDate(),
                        daysLeft);
            } else {
                log.warn("UserProfile not found for userId {}, skipped sending expiring email", sub.getUserId());
            }

            sub.setExpiringSoonNotifiedAt(now);
            userSubscriptionRepository.save(sub);
        }
        if (!expiringSoon.isEmpty()) {
            log.info("Sent expiring-soon in-app & email notifications to {} subscriptions", expiringSoon.size());
        }
    }
}
