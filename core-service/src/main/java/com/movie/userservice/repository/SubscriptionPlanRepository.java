package com.movie.userservice.repository;

import com.movie.userservice.entity.SubscriptionPlan;
import com.movie.userservice.enums.PlanTier;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface SubscriptionPlanRepository extends JpaRepository<SubscriptionPlan, UUID> {

    List<SubscriptionPlan> findAllByIsActiveTrueOrderByDisplayOrderAsc();

    List<SubscriptionPlan> findAllByOrderByDisplayOrderAsc();

    @EntityGraph(attributePaths = {
            "planFeatures", "planFeatures.feature",
            "prices"
    })
    @Query("select p from SubscriptionPlan p where p.isActive = true order by p.displayOrder asc")
    List<SubscriptionPlan> findAllActiveWithFeatures();

    @EntityGraph(attributePaths = {
            "planFeatures", "planFeatures.feature",
            "prices"
    })
    @Query("select p from SubscriptionPlan p order by p.displayOrder asc")
    List<SubscriptionPlan> findAllWithFeaturesOrderByDisplayOrderAsc();

    @EntityGraph(attributePaths = {
            "planFeatures", "planFeatures.feature",
            "prices"
    })
    @Query("select p from SubscriptionPlan p where p.id = :id")
    Optional<SubscriptionPlan> findWithFeaturesById(@Param("id") UUID id);

    List<SubscriptionPlan> findAllByTierAndIsActiveTrue(PlanTier tier);

    Optional<SubscriptionPlan> findBySlug(String slug);

    boolean existsBySlugAndIdNot(String slug, UUID id);
}
