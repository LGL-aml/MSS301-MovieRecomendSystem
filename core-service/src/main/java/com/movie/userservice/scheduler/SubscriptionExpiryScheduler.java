package com.movie.userservice.scheduler;

import com.movie.userservice.repository.UserSubscriptionRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

/**
 * Scheduled job that expires overdue subscriptions.
 * Runs daily at 2:00 AM (configurable via app.subscription.expiry-check-cron).
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class SubscriptionExpiryScheduler {

    private final UserSubscriptionRepository userSubscriptionRepository;

    @Scheduled(cron = "${app.subscription.expiry-check-cron:0 0 2 * * *}")
    @Transactional
    public void expireOverdueSubscriptions() {
        log.info("Running subscription expiry check...");
        int expiredCount = userSubscriptionRepository.expireOverdueSubscriptions(LocalDateTime.now());
        if (expiredCount > 0) {
            log.info("Expired {} overdue subscriptions", expiredCount);
        } else {
            log.debug("No overdue subscriptions found");
        }
    }
}
