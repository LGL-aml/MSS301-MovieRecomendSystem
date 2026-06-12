package com.movie.userservice.dto.response;

import com.fasterxml.jackson.annotation.JsonProperty;

public record CatalogMovieTmdbResponse(
        String type,
        Double voteAverage,
        Integer voteCount,
        @JsonProperty("vote_average") Double voteAverageSnakeCase,
        @JsonProperty("vote_count") Integer voteCountSnakeCase
) {
}
