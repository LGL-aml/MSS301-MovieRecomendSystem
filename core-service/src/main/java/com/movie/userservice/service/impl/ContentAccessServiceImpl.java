package com.movie.userservice.service.impl;

import com.movie.userservice.entity.Movie;
import com.movie.userservice.enums.PremiumType;
import com.movie.userservice.repository.UserSubscriptionRepository;
import com.movie.userservice.service.ContentAccessService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.UUID;
import java.time.LocalDateTime;
import java.util.Locale;

@Service
@RequiredArgsConstructor
@Slf4j
public class ContentAccessServiceImpl implements ContentAccessService {

    private final UserSubscriptionRepository userSubscriptionRepository;

    @Value("${app.subscription.free-episode-limit:2}")
    private int defaultFreeEpisodeLimit;

    @Override
    public boolean hasActiveSubscription(UUID userId) {
        if (userId == null) {
            return false;
        }
        return userSubscriptionRepository.existsEffectiveSubscription(userId, LocalDateTime.now());
    }

    @Override
    public boolean hasVipAccess(UUID userId) {
        if (userId == null) {
            return false;
        }
        return userSubscriptionRepository.findEffectiveSubscription(userId, LocalDateTime.now())
                .map(subscription -> subscription.getPlan().getSlug())
                .map(this::isPaidPlan)
                .orElse(false);
    }

    @Override
    public boolean hasPremiumAccess(UUID userId) {
        if (userId == null) {
            return false;
        }
        return userSubscriptionRepository.findEffectiveSubscription(userId, LocalDateTime.now())
                .map(subscription -> subscription.getPlan().getSlug())
                .map(this::isPremiumOnlyPlan)
                .orElse(false);
    }

    /**
     * Any active VIP or Premium plan grants VIP content access.
     */
    private boolean isPaidPlan(String slug) {
        if (slug == null) return false;
        String normalized = slug.toLowerCase(Locale.ROOT);
        return normalized.startsWith("vip") || normalized.startsWith("premium");
    }

    /**
     * Only Premium plans grant Premium content access.
     */
    private boolean isPremiumOnlyPlan(String slug) {
        if (slug == null) return false;
        return slug.toLowerCase(Locale.ROOT).startsWith("premium");
    }
    @Override
    public boolean canAccessEpisode(UUID userId, Movie movie, int episodeIndex) {
        PremiumType premiumType = getEffectivePremiumType(movie);

        return switch (premiumType) {
            case FREE -> true;
            case VIP -> hasVipAccess(userId);
            case PREMIUM -> hasPremiumAccess(userId);
            case FREEMIUM -> {
                int freeLimit = getFreeEpisodeLimit(movie);
                if (episodeIndex < freeLimit) {
                    yield true;
                }
                yield hasVipAccess(userId);
            }
        };
    }

    @Override
    public int getFreeEpisodeLimit(Movie movie) {
        if (movie.getFreeEpisodeLimit() != null) {
            return movie.getFreeEpisodeLimit();
        }
        return defaultFreeEpisodeLimit;
    }

    @Override
    public PremiumType getEffectivePremiumType(Movie movie) {
        if (movie.getPremiumType() != null) {
            return movie.getPremiumType();
        }

        String episodeTotal = movie.getEpisodeTotal();
        if (episodeTotal == null || episodeTotal.isBlank()) {
            return PremiumType.VIP; // Unknown = treat as single movie, accessible to VIPs by default
        }

        try {
            int total = Integer.parseInt(episodeTotal.trim());
            return total <= 1 ? PremiumType.VIP : PremiumType.FREEMIUM;
        } catch (NumberFormatException e) {
            return PremiumType.FREEMIUM;
        }
    }
}
