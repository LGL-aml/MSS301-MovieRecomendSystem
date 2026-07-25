package com.movie.userservice.service;

import com.movie.userservice.entity.Movie;
import com.movie.userservice.enums.PremiumType;

import java.util.UUID;


public interface ContentAccessService {


    boolean hasActiveSubscription(UUID userId);

    boolean hasVipAccess(UUID userId);

    boolean hasPremiumAccess(UUID userId);
    boolean canAccessEpisode(UUID userId, Movie movie, int episodeIndex);

    /**
     * Single source of truth for plan-gated access: user's effective plan tier
     * must satisfy the movie's effective PremiumType. Used by both the catalog
     * (lock badges) and the stream token endpoint so they can never disagree.
     */
    boolean hasPlanAccess(UUID userId, PremiumType effectivePremiumType);


    int getFreeEpisodeLimit(Movie movie);


    PremiumType getEffectivePremiumType(Movie movie);
}
