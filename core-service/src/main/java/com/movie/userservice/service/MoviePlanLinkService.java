package com.movie.userservice.service;

import com.movie.userservice.entity.Movie;
import com.movie.userservice.enums.PremiumType;

import java.util.Collection;
import java.util.UUID;

/**
 * Keeps movie ↔ subscription_plan links in sync with premium settings / admin overrides.
 */
public interface MoviePlanLinkService {

    /**
     * Auto-assign allowed plans from premium type:
     * FREE → none; VIP/FREEMIUM → VIP+PREMIUM; PREMIUM → PREMIUM only.
     */
    void syncFromPremiumType(Movie movie, PremiumType premiumType);

    /** Explicit override: replace allowed plans with the given plan IDs. */
    void setAllowedPlans(Movie movie, Collection<UUID> planIds);
}
