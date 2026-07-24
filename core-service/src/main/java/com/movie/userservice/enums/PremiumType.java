package com.movie.userservice.enums;

/**
 * Controls how content access is gated for a movie.
 *
 * <ul>
 *   <li>{@code FREE} — No subscription required, all episodes are accessible.</li>
 *   <li>{@code FREEMIUM} — First N episodes are free (configurable via {@code free_episode_limit}),
 *       remaining episodes require an active subscription. Default for series.</li>
 *   <li>{@code PREMIUM} — All content requires an active subscription. Default for single movies.</li>
 * </ul>
 */
public enum PremiumType {
    FREE,
    FREEMIUM,
    VIP,
    PREMIUM
}
