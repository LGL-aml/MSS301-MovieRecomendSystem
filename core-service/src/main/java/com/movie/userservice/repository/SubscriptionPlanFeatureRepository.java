package com.movie.userservice.repository;

import com.movie.userservice.entity.SubscriptionPlanFeature;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface SubscriptionPlanFeatureRepository extends JpaRepository<SubscriptionPlanFeature, UUID> {

    List<SubscriptionPlanFeature> findAllByPlanId(UUID planId);

    boolean existsByFeatureId(UUID featureId);

    long countByFeatureId(UUID featureId);

    @Query("""
            SELECT spf FROM SubscriptionPlanFeature spf
            JOIN FETCH spf.feature
            WHERE spf.plan.id = :planId AND spf.feature.code = :featureCode
            """)
    Optional<SubscriptionPlanFeature> findByPlanIdAndFeatureCode(
            @Param("planId") UUID planId,
            @Param("featureCode") String featureCode);

    @Query("""
            SELECT spf.value FROM SubscriptionPlanFeature spf
            WHERE spf.plan.id = :planId AND spf.feature.code = :featureCode
            """)
    Optional<String> findValueByPlanIdAndFeatureCode(
            @Param("planId") UUID planId,
            @Param("featureCode") String featureCode);
}
