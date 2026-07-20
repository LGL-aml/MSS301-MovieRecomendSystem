package com.movie.userservice.repository;

import com.movie.userservice.entity.AdCampaign;
import com.movie.userservice.enums.AdType;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface AdCampaignRepository extends JpaRepository<AdCampaign, UUID> {
    List<AdCampaign> findByAdTypeAndActiveTrue(AdType adType);

    long countByActiveTrue();
}
