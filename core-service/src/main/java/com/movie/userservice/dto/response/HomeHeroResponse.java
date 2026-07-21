package com.movie.userservice.dto.response;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.time.Instant;
import java.util.List;

public record HomeHeroResponse(
        String title,
        String strategy,
        @JsonProperty("trend_window_days") int trendWindowDays,
        @JsonProperty("generated_at") Instant generatedAt,
        List<HomeHeroItemResponse> items
) {
}
