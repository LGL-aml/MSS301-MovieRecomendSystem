package com.movie.userservice.util;

import com.movie.userservice.entity.Movie;
import com.movie.userservice.enums.ContentLifecycleStatus;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MoviePublicationPolicyTest {

    private final LocalDateTime now = LocalDateTime.of(2026, 7, 23, 12, 0);

    @Test
    void allowsPublishedMovieInsideAvailabilityWindow() {
        Movie movie = Movie.builder()
                .isVisible(true)
                .lifecycleStatus(ContentLifecycleStatus.PUBLISHED)
                .availabilityStartAt(now.minusDays(1))
                .availabilityEndAt(now.plusDays(1))
                .build();

        assertTrue(MoviePublicationPolicy.isPubliclyAvailable(movie, now));
    }

    @Test
    void rejectsDraftScheduledAndExpiredMoviesEvenWhenVisibleFlagIsStale() {
        Movie draft = Movie.builder().isVisible(true).lifecycleStatus(ContentLifecycleStatus.DRAFT).build();
        Movie scheduled = Movie.builder().isVisible(true).lifecycleStatus(ContentLifecycleStatus.PUBLISHED)
                .availabilityStartAt(now.plusMinutes(1)).build();
        Movie expired = Movie.builder().isVisible(true).lifecycleStatus(ContentLifecycleStatus.PUBLISHED)
                .availabilityEndAt(now).build();

        assertFalse(MoviePublicationPolicy.isPubliclyAvailable(draft, now));
        assertFalse(MoviePublicationPolicy.isPubliclyAvailable(scheduled, now));
        assertFalse(MoviePublicationPolicy.isPubliclyAvailable(expired, now));
    }
}
