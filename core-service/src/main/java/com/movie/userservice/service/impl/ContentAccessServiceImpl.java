package com.movie.userservice.service.impl;

import com.movie.userservice.entity.Movie;
import com.movie.userservice.entity.SubscriptionPlan;
import com.movie.userservice.enums.PlanTier;
import com.movie.userservice.enums.PremiumType;
import com.movie.userservice.repository.UserSubscriptionRepository;
import com.movie.userservice.service.ContentAccessService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.Locale;
import java.util.UUID;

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
                .map(subscription -> subscription.getPlan())
                .map(this::isPaidPlan)
                .orElse(false);
    }

    @Override
    public boolean hasPremiumAccess(UUID userId) {
        if (userId == null) {
            return false;
        }
        return userSubscriptionRepository.findEffectiveSubscription(userId, LocalDateTime.now())
                .map(subscription -> subscription.getPlan())
                .map(this::isPremiumOnlyPlan)
                .orElse(false);
    }

    private boolean isPaidPlan(SubscriptionPlan plan) {
        if (plan == null) {
            return false;
        }
        if (plan.getTier() != null) {
            return plan.getTier() == PlanTier.VIP || plan.getTier() == PlanTier.PREMIUM;
        }
        return isPaidSlug(plan.getSlug());
    }

    private boolean isPremiumOnlyPlan(SubscriptionPlan plan) {
        if (plan == null) {
            return false;
        }
        if (plan.getTier() != null) {
            return plan.getTier() == PlanTier.PREMIUM;
        }
        return isPremiumSlug(plan.getSlug());
    }

    private boolean isPaidSlug(String slug) {
        if (slug == null) return false;
        String normalized = slug.toLowerCase(Locale.ROOT);
        return normalized.startsWith("vip") || normalized.startsWith("premium");
    }

    private boolean isPremiumSlug(String slug) {
        if (slug == null) return false;
        return slug.toLowerCase(Locale.ROOT).startsWith("premium");
    }

    @Override
    public boolean canAccessEpisode(UUID userId, Movie movie, int episodeIndex) {
        PremiumType premiumType = getEffectivePremiumType(movie);

        return switch (premiumType) {
            case FREE -> true;
            case FREEMIUM -> {
                int freeLimit = getFreeEpisodeLimit(movie);
                if (episodeIndex < freeLimit) {
                    yield true;
                }
                yield hasPlanAccess(userId, premiumType);
            }
            case VIP, PREMIUM -> hasPlanAccess(userId, premiumType);
        };
    }

    /**
     * Tier hierarchy is the single access rule: FREE < VIP < PREMIUM.
     * A PREMIUM plan unlocks VIP content; a VIP plan does not unlock PREMIUM content.
     */
    @Override
    public boolean hasPlanAccess(UUID userId, PremiumType premiumType) {
        if (premiumType == PremiumType.FREE) {
            return true;
        }
        if (userId == null) {
            return false;
        }
        return switch (premiumType) {
            case FREE -> true;
            case VIP, FREEMIUM -> hasVipAccess(userId);
            case PREMIUM -> hasPremiumAccess(userId);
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
            return PremiumType.VIP;
        }

        try {
            int total = Integer.parseInt(episodeTotal.trim());
            return total <= 1 ? PremiumType.VIP : PremiumType.FREEMIUM;
        } catch (NumberFormatException e) {
            return PremiumType.FREEMIUM;
        }
    }
}
