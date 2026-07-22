package com.movie.userservice.dto.response;

import com.fasterxml.jackson.annotation.JsonProperty;

public record HomeHeroItemResponse(
        CatalogMovieResponse movie,
        @JsonProperty("placement_source") String placementSource,
        @JsonProperty("trend_score") Double trendScore,
        int position
) {
}
