package com.movie.userservice.repository;

import com.movie.userservice.entity.UserSubscription;
import com.movie.userservice.enums.SubscriptionStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface UserSubscriptionRepository extends JpaRepository<UserSubscription, UUID>, JpaSpecificationExecutor<UserSubscription> {

    @EntityGraph(attributePaths = {"plan"})
    Optional<UserSubscription> findFirstByUserIdAndStatusOrderByEndDateDesc(UUID userId, SubscriptionStatus status);

    boolean existsByUserIdAndStatus(UUID userId, SubscriptionStatus status);

    List<UserSubscription> findAllByUserIdOrderByCreatedAtDesc(UUID userId);

    Page<UserSubscription> findAllByOrderByCreatedAtDesc(Pageable pageable);

    Optional<UserSubscription> findFirstByPaymentTransactionId(UUID paymentTransactionId);

    @Query("SELECT s FROM UserSubscription s WHERE s.status = :status AND s.endDate < :now")
    List<UserSubscription> findExpiredSubscriptions(
            @Param("status") SubscriptionStatus status,
            @Param("now") LocalDateTime now);

    @Modifying
    @Query("UPDATE UserSubscription s SET s.status = 'EXPIRED' WHERE s.status = 'ACTIVE' AND s.endDate < :now")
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
}
