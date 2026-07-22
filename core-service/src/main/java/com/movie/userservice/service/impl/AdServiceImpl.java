package com.movie.userservice.service.impl;

import com.movie.userservice.dto.request.AdCampaignRequest;
import com.movie.userservice.dto.response.AdResponse;
import com.movie.userservice.entity.AdCampaign;
import com.movie.userservice.entity.AdEvent;
import com.movie.userservice.enums.AdEventType;
import com.movie.userservice.enums.AdType;
import com.movie.userservice.exception.AppException;
import com.movie.userservice.exception.ErrorCode;
import com.movie.userservice.repository.AdCampaignRepository;
import com.movie.userservice.repository.AdEventRepository;
import com.movie.userservice.service.AdService;
import com.movie.userservice.service.ContentAccessService;
import com.movie.userservice.util.JwtUserContext;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Random;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class AdServiceImpl implements AdService {

    private final AdCampaignRepository campaignRepository;
    private final AdEventRepository eventRepository;
    private final ContentAccessService contentAccessService;
    private final Random random = new Random();

    /** Serve an ad of the given type, or null if the viewer is ad-free (active subscriber) or none available. */
    @Override
    @Transactional(readOnly = true)
    public AdResponse serve(AdType type) {
        UUID userId = JwtUserContext.getCurrentAccountIdOrNull();
        if (userId != null && contentAccessService.hasActiveSubscription(userId)) {
            return null; // Ad-free for active subscribers.
        }
        List<AdCampaign> ads = campaignRepository.findByAdTypeAndActiveTrue(type);
        if (ads.isEmpty()) {
            return null;
        }
        return toResponse(pickWeighted(ads));
    }

    @Override
    @Transactional
    public void recordEvent(UUID campaignId, AdEventType type) {
        if (!campaignRepository.existsById(campaignId)) {
            throw new AppException(ErrorCode.RESOURCE_NOT_FOUND);
        }
        eventRepository.save(AdEvent.builder()
                .campaignId(campaignId)
                .accountId(JwtUserContext.getCurrentAccountIdOrNull())
                .eventType(type)
                .build());
    }

    // --- Admin ---

    @Override
    @Transactional(readOnly = true)
    public List<AdCampaign> listAll() {
        return campaignRepository.findAll();
    }

    @Override
    @Transactional
    public AdCampaign create(AdCampaignRequest request) {
        AdCampaign campaign = AdCampaign.builder()
                .name(request.name())
                .adType(request.adType())
                .mediaUrl(request.mediaUrl())
                .clickUrl(request.clickUrl())
                .active(true)
                .weight(request.weight() == null ? 1 : Math.max(1, request.weight()))
                .skipAfterSeconds(request.skipAfterSeconds())
                .build();
        return campaignRepository.save(campaign);
    }

    @Override
    @Transactional
    public AdCampaign setActive(UUID id, boolean active) {
        AdCampaign campaign = campaignRepository.findById(id)
                .orElseThrow(() -> new AppException(ErrorCode.RESOURCE_NOT_FOUND));
        campaign.setActive(active);
        return campaignRepository.save(campaign);
    }

    private AdCampaign pickWeighted(List<AdCampaign> ads) {
        int total = ads.stream().mapToInt(a -> Math.max(1, a.getWeight())).sum();
        int roll = random.nextInt(total);
        int acc = 0;
        for (AdCampaign ad : ads) {
            acc += Math.max(1, ad.getWeight());
            if (roll < acc) {
                return ad;
            }
        }
        return ads.get(0);
    }

    private AdResponse toResponse(AdCampaign ad) {
        return new AdResponse(ad.getId(), ad.getName(), ad.getAdType().name(),
                ad.getMediaUrl(), ad.getClickUrl(), ad.getSkipAfterSeconds());
    }
}
