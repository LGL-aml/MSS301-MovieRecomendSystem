package com.movie.userservice.service;

import com.movie.userservice.dto.request.AdCampaignRequest;
import com.movie.userservice.dto.response.AdResponse;
import com.movie.userservice.entity.AdCampaign;
import com.movie.userservice.enums.AdEventType;
import com.movie.userservice.enums.AdType;

import java.util.List;
import java.util.UUID;

public interface AdService {

    AdResponse serve(AdType type);

    void recordEvent(UUID campaignId, AdEventType type);

    List<AdCampaign> listAll();

    AdCampaign create(AdCampaignRequest request);

    AdCampaign setActive(UUID id, boolean active);
}
