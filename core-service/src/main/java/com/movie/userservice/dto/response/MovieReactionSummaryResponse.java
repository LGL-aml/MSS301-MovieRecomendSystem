package com.movie.userservice.dto.response;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.UUID;

public record MovieReactionSummaryResponse(
        @JsonProperty("movie_id") UUID movieId,
        @JsonProperty("movie_slug") String movieSlug,
        long likes,
        long dislikes,
        @JsonProperty("my_reaction") String myReaction
) {
}
