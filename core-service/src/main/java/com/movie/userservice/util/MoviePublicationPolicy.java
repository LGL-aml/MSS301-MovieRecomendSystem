package com.movie.userservice.util;

import com.movie.userservice.entity.Movie;
import com.movie.userservice.enums.ContentLifecycleStatus;

import java.time.LocalDateTime;

/** Single source of truth for whether a title may appear on the public catalog. */
public final class MoviePublicationPolicy {

    private MoviePublicationPolicy() {
    }

    public static boolean isPubliclyAvailable(Movie movie, LocalDateTime now) {
        if (movie == null || !movie.isVisible()) {
            return false;
        }
        ContentLifecycleStatus status = movie.getLifecycleStatus();
        // Null is retained for legacy rows created before the lifecycle workflow existed.
        if (status != null && status != ContentLifecycleStatus.PUBLISHED) {
            return false;
        }
        return (movie.getAvailabilityStartAt() == null || !movie.getAvailabilityStartAt().isAfter(now))
                && (movie.getAvailabilityEndAt() == null || movie.getAvailabilityEndAt().isAfter(now));
    }
}
