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
    public boolean hasPremiumAccess(UUID userId) {
        if (userId == null) {
            return false;
        }
        return userSubscriptionRepository.findEffectiveSubscription(userId, LocalDateTime.now())
                .map(subscription -> subscription.getPlan().getSlug())
                .map(slug -> slug != null && slug.toLowerCase(Locale.ROOT).startsWith("premium-"))
                .orElse(false);
    }

    @Override
    public boolean canAccessEpisode(UUID userId, Movie movie, int episodeIndex) {
        PremiumType premiumType = getEffectivePremiumType(movie);

        return switch (premiumType) {
            case FREE -> true;
            case PREMIUM -> hasPremiumAccess(userId);
            case FREEMIUM -> {
                int freeLimit = getFreeEpisodeLimit(movie);
                if (episodeIndex < freeLimit) {
                    yield true;
                }
                yield hasPremiumAccess(userId);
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
            return PremiumType.PREMIUM; // Unknown = treat as single movie
        }

        try {
            int total = Integer.parseInt(episodeTotal.trim());
            return total <= 1 ? PremiumType.PREMIUM : PremiumType.FREEMIUM;
        } catch (NumberFormatException e) {
            return PremiumType.FREEMIUM;
        }
    }
}
