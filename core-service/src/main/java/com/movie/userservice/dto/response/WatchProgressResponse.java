package com.movie.userservice.dto.response;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.time.LocalDateTime;
import java.util.UUID;

public record WatchProgressResponse(
        UUID id,
        @JsonProperty("movie_id") UUID movieId,
        @JsonProperty("movie_slug") String movieSlug,
        @JsonProperty("episode_slug") String episodeSlug,
        @JsonProperty("current_seconds") double currentSeconds,
        @JsonProperty("duration_seconds") double durationSeconds,
        double progress,
        boolean completed,
        @JsonProperty("updated_at") LocalDateTime updatedAt
) {
}
