package com.movie.userservice.service;

import com.movie.userservice.entity.Movie;
import com.movie.userservice.enums.PremiumType;

import java.util.UUID;

/**
 * Core service for checking content access based on user subscription status.
 */
public interface ContentAccessService {

    /**
     * Check if user has an active subscription.
     *
     * @param userId the user's account ID (from JWT)
     * @return true if the user has an ACTIVE subscription that hasn't expired
     */
    boolean hasActiveSubscription(UUID userId);

    /**
     * Check if a user can access a specific episode of a movie.
     *
     * @param userId       the user's account ID (null for anonymous users)
     * @param movie        the movie entity
     * @param episodeIndex zero-based index of the episode in sort order
     * @return true if the user can access this episode
     */
    boolean canAccessEpisode(UUID userId, Movie movie, int episodeIndex);

    /**
     * Get the number of episodes viewable without subscription.
     */
    int getFreeEpisodeLimit(Movie movie);

    /**
     * Determine the effective premium type for a movie.
     * Uses admin override if set, otherwise auto-detects from episode data.
     */
    PremiumType getEffectivePremiumType(Movie movie);
}
