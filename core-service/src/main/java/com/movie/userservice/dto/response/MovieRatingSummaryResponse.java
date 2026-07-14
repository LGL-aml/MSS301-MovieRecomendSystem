package com.movie.userservice.dto.response;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.UUID;

public record MovieRatingSummaryResponse(
        @JsonProperty("movie_id") UUID movieId,
        @JsonProperty("movie_slug") String movieSlug,
        @JsonProperty("average_rating") double averageRating,
        @JsonProperty("rating_count") long ratingCount,
        @JsonProperty("user_rating") Integer userRating
) {
}
