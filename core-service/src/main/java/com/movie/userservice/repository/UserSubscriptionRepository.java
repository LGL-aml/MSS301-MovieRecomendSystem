package com.movie.userservice.repository;

import com.movie.userservice.entity.UserSubscription;
import com.movie.userservice.enums.SubscriptionStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import jakarta.persistence.LockModeType;

@Repository
public interface UserSubscriptionRepository extends JpaRepository<UserSubscription, UUID>, JpaSpecificationExecutor<UserSubscription> {

    @EntityGraph(attributePaths = {"plan"})
    Optional<UserSubscription> findFirstByUserIdAndStatusOrderByEndDateDesc(UUID userId, SubscriptionStatus status);

    boolean existsByUserIdAndStatus(UUID userId, SubscriptionStatus status);

    /**
     * The subscription that currently governs entitlements: it must have started
     * (scheduled downgrades have a future startDate) and, among the covering ones,
     * the highest tier wins so a stacked lower-tier purchase can never demote the user early.
     */
    @EntityGraph(attributePaths = {"plan"})
    @Query("""
            SELECT s FROM UserSubscription s
            WHERE s.userId = :userId
              AND s.status = 'ACTIVE'
              AND s.startDate <= :now
              AND s.endDate > :now
            ORDER BY CASE
                WHEN s.plan.tier = com.movie.userservice.enums.PlanTier.PREMIUM THEN 2
                WHEN s.plan.tier = com.movie.userservice.enums.PlanTier.VIP THEN 1
                ELSE 0 END DESC,
                s.endDate DESC
            """)
    List<UserSubscription> findEffectiveSubscriptions(
            @Param("userId") UUID userId,
            @Param("now") LocalDateTime now,
            Pageable pageable);

    default Optional<UserSubscription> findEffectiveSubscription(UUID userId, LocalDateTime now) {
        return findEffectiveSubscriptions(userId, now, PageRequest.of(0, 1)).stream().findFirst();
    }

    @Query("""
            SELECT CASE WHEN COUNT(s) > 0 THEN true ELSE false END
            FROM UserSubscription s
            WHERE s.userId = :userId
              AND s.status = 'ACTIVE'
              AND s.startDate <= :now
              AND s.endDate > :now
            """)
    boolean existsEffectiveSubscription(
            @Param("userId") UUID userId,
            @Param("now") LocalDateTime now);

    @EntityGraph(attributePaths = {"plan"})
    List<UserSubscription> findAllByUserIdAndStatusOrderByCreatedAtDesc(
            UUID userId, SubscriptionStatus status);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT s FROM UserSubscription s WHERE s.userId = :userId ORDER BY s.createdAt DESC")
    List<UserSubscription> lockAllByUserId(@Param("userId") UUID userId);

    List<UserSubscription> findAllByUserIdOrderByCreatedAtDesc(UUID userId);

    Page<UserSubscription> findAllByOrderByCreatedAtDesc(Pageable pageable);

    Optional<UserSubscription> findFirstByPaymentTransactionId(UUID paymentTransactionId);

    @Query("SELECT s FROM UserSubscription s WHERE s.status = :status AND s.endDate <= :now")
    List<UserSubscription> findExpiredSubscriptions(
            @Param("status") SubscriptionStatus status,
            @Param("now") LocalDateTime now);

    @Modifying
    @Query("UPDATE UserSubscription s SET s.status = 'EXPIRED' WHERE s.status = 'ACTIVE' AND s.endDate <= :now")
    int expireOverdueSubscriptions(@Param("now") LocalDateTime now);

    @EntityGraph(attributePaths = {"plan"})
    List<UserSubscription> findAllByStatus(SubscriptionStatus status);

    /** Active subscriptions ending within a window that haven't been warned yet. */
    @EntityGraph(attributePaths = {"plan"})
    @Query("SELECT s FROM UserSubscription s WHERE s.status = 'ACTIVE' " +
            "AND s.endDate BETWEEN :now AND :until AND s.expiringSoonNotifiedAt IS NULL")
    List<UserSubscription> findExpiringSoonNotNotified(
            @Param("now") LocalDateTime now,
            @Param("until") LocalDateTime until);

    long countByStatus(SubscriptionStatus status);

    boolean existsByPlan_IdAndStatus(UUID planId, SubscriptionStatus status);
}
