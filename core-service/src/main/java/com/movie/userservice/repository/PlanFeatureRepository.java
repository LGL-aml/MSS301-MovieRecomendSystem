package com.movie.userservice.repository;

import com.movie.userservice.entity.PlanFeature;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface PlanFeatureRepository extends JpaRepository<PlanFeature, UUID> {

    Optional<PlanFeature> findByCode(String code);

    boolean existsByCode(String code);

    boolean existsByCodeAndIdNot(String code, UUID id);

    List<PlanFeature> findAllByIsActiveTrueOrderByDisplayOrderAsc();

    List<PlanFeature> findAllByOrderByDisplayOrderAsc();
}
