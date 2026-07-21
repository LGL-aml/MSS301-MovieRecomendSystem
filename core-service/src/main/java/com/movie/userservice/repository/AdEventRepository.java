package com.movie.userservice.repository;

import com.movie.userservice.entity.AdEvent;
import com.movie.userservice.enums.AdEventType;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface AdEventRepository extends JpaRepository<AdEvent, UUID> {
    long countByCampaignIdAndEventType(UUID campaignId, AdEventType eventType);
}
