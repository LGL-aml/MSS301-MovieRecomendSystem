package com.movie.userservice.repository;

import com.movie.userservice.entity.SubscriptionPlan;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface SubscriptionPlanRepository extends JpaRepository<SubscriptionPlan, UUID> {

    List<SubscriptionPlan> findAllByIsActiveTrueOrderByDisplayOrderAsc();

    List<SubscriptionPlan> findAllByOrderByDisplayOrderAsc();

    Optional<SubscriptionPlan> findBySlug(String slug);

    boolean existsBySlugAndIdNot(String slug, UUID id);
}
