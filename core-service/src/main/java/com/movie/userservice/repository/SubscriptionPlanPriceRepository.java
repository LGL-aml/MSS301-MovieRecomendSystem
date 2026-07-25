package com.movie.userservice.repository;

import com.movie.userservice.entity.SubscriptionPlanPrice;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface SubscriptionPlanPriceRepository extends JpaRepository<SubscriptionPlanPrice, UUID> {

    @EntityGraph(attributePaths = {"plan", "plan.planFeatures", "plan.planFeatures.feature"})
    @Query("select p from SubscriptionPlanPrice p where p.id = :id")
    Optional<SubscriptionPlanPrice> findWithPlanById(@Param("id") UUID id);

    List<SubscriptionPlanPrice> findAllByPlanIdOrderByDurationMonthsAsc(UUID planId);

    Optional<SubscriptionPlanPrice> findByPlanIdAndDurationMonths(UUID planId, Integer durationMonths);

    boolean existsByPlanIdAndDurationMonthsAndIdNot(UUID planId, Integer durationMonths, UUID id);
}
