package com.movie.userservice.enums;

/**
 * Logical subscription tier used for comparison UI and content entitlement.
 * Duration variants (1/6/12 months) share the same tier.
 */
public enum PlanTier {
    FREE,
    VIP,
    PREMIUM;

    /** Entitlement rank: FREE(0) < VIP(1) < PREMIUM(2). Higher rank unlocks lower-rank content. */
    public int rank() {
        return ordinal();
    }
}
