package com.movie.userservice.dto.response;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

public record ContinueWatchingItemResponse(
        @JsonProperty("movie_id") UUID movieId,
        @JsonProperty("movie_slug") String movieSlug,
        String name,
        @JsonProperty("origin_name") String originName,
        @JsonProperty("poster_url") String posterUrl,
        @JsonProperty("thumb_url") String thumbUrl,
        Integer year,
        @JsonProperty("episode_current") String episodeCurrent,
        @JsonProperty("episode_total") String episodeTotal,
        String quality,
        String time,
        List<String> categories,
        @JsonProperty("episode_slug") String episodeSlug,
        @JsonProperty("episode_name") String episodeName,
        @JsonProperty("current_seconds") double currentSeconds,
        @JsonProperty("duration_seconds") double durationSeconds,
        double progress,
        @JsonProperty("updated_at") LocalDateTime updatedAt
) {
}
